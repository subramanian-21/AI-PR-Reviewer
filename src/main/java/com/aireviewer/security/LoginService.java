package com.aireviewer.security;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.crypto.CryptoService;
import com.aireviewer.common.enums.*;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.*;
import com.aireviewer.domain.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Upserts the user + platform connection on every login; on first login creates the user's own team. */
@Service
@RequiredArgsConstructor
public class LoginService {

    private final UserRepository userRepository;
    private final UserConnectionRepository connectionRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamInviteRepository teamInviteRepository;
    private final CryptoService cryptoService;
    private final AuditService auditService;

    @Value("${app.bootstrap.admin-login:}")
    private String bootstrapAdminLogin;

    public record LoginProfile(Long platformId, String externalId, String login, String name, String email, String avatarUrl, String accessToken) {
    }

    @Transactional
    public User onLogin(LoginProfile profile) {
        UserConnection connection = connectionRepository
                .findByPlatformIdAndExternalUserId(profile.platformId(), profile.externalId())
                .orElse(null);
        User user;
        boolean firstLogin = connection == null;
        if (firstLogin) {
            user = new User();
            user = userRepository.save(user);
            connection = new UserConnection();
            connection.setUserId(user.getId());
            connection.setPlatformId(profile.platformId());
            connection.setExternalUserId(profile.externalId());
        } else {
            user = userRepository.findById(connection.getUserId()).orElseThrow();
        }
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new IllegalStateException("This account is disabled");
        }
        user.setName(profile.name() == null || profile.name().isBlank() ? profile.login() : profile.name());
        if (profile.email() != null) {
            user.setEmail(profile.email());
        }
        user.setAvatarUrl(profile.avatarUrl());
        user.setLastLoginAt(Instant.now());
        if (bootstrapAdminLogin != null && !bootstrapAdminLogin.isBlank()
                && bootstrapAdminLogin.trim().equalsIgnoreCase(profile.login())) {
            user.setSystemAdmin(true);
        }
        connection.setLogin(profile.login());
        connection.setAccessTokenEnc(cryptoService.encrypt(profile.accessToken()));
        connection.setStatus(ConnectionStatus.ACTIVE);
        connectionRepository.save(connection);

        if (firstLogin) {
            Team team = new Team();
            team.setName(profile.login() + "'s team");
            team.setCreatedBy(user.getId());
            team = teamRepository.save(team);
            TeamMember member = new TeamMember();
            member.setTeamId(team.getId());
            member.setUserId(user.getId());
            member.setRole(TeamRole.ADMIN);
            teamMemberRepository.save(member);
            auditService.record(team.getId(), user.getId(), AuditAction.TEAM_CREATED, TargetType.TEAM, team.getId(),
                    Json.map("name", team.getName()));
        }
        acceptPendingInvites(user, profile);
        return user;
    }

    private void acceptPendingInvites(User user, LoginProfile profile) {
        List<TeamInvite> invites = teamInviteRepository
                .findByPlatformIdAndLoginIgnoreCaseAndStatus(profile.platformId(), profile.login(), InviteStatus.PENDING);
        for (TeamInvite invite : invites) {
            if (invite.getExpiresAt().isBefore(Instant.now())) {
                invite.setStatus(InviteStatus.EXPIRED);
                continue;
            }
            if (teamMemberRepository.findByTeamIdAndUserId(invite.getTeamId(), user.getId()).isEmpty()) {
                TeamMember member = new TeamMember();
                member.setTeamId(invite.getTeamId());
                member.setUserId(user.getId());
                member.setRole(invite.getRole());
                teamMemberRepository.save(member);
                auditService.record(invite.getTeamId(), user.getId(), AuditAction.MEMBER_JOINED, TargetType.MEMBER, user.getId(),
                        Json.map("login", profile.login(), "role", invite.getRole().name()));
            }
            invite.setStatus(InviteStatus.ACCEPTED);
        }
    }
}
