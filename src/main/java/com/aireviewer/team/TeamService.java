package com.aireviewer.team;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.crypto.CryptoService;
import com.aireviewer.common.enums.*;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.*;
import com.aireviewer.domain.repository.*;
import com.aireviewer.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TeamService {

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamInviteRepository teamInviteRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final UserRepository userRepository;
    private final UserConnectionRepository connectionRepository;
    private final AuditLogRepository auditLogRepository;
    private final AccessGuard accessGuard;
    private final AuditService auditService;
    private final CryptoService cryptoService;

    @Transactional(readOnly = true)
    public Map<String, Object> me(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        List<Map<String, Object>> teams = new ArrayList<>();
        for (TeamMember m : teamMemberRepository.findByUserId(userId)) {
            teamRepository.findById(m.getTeamId()).ifPresent(t -> teams.add(Json.map("id", t.getId(), "name", t.getName(), "role", m.getRole())));
        }
        List<Map<String, Object>> connections = new ArrayList<>();
        connectionRepository.findByUserId(userId).forEach(c ->
                connections.add(Json.map("platformId", c.getPlatformId(), "login", c.getLogin(), "status", c.getStatus())));
        return Json.map("user", user, "teams", teams, "connections", connections);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(Long teamId, Long userId) {
        TeamRole role = accessGuard.requireTeamMember(userId, teamId);
        Team team = teamRepository.findById(teamId).orElseThrow(() -> ApiException.notFound("Team"));
        return Json.map("team", team, "myRole", role, "members", members(teamId),
                "invites", role == TeamRole.ADMIN ? teamInviteRepository.findByTeamIdOrderByCreatedAtDesc(teamId) : List.of());
    }

    @Transactional
    public Team rename(Long teamId, Long userId, String name) {
        accessGuard.requireTeamAdmin(userId, teamId);
        if (name == null || name.isBlank()) {
            throw ApiException.badRequest("Name is required");
        }
        Team team = teamRepository.findById(teamId).orElseThrow(() -> ApiException.notFound("Team"));
        String old = team.getName();
        team.setName(name.trim());
        auditService.record(teamId, userId, AuditAction.TEAM_RENAMED, TargetType.TEAM, teamId, Json.map("from", old, "to", team.getName()));
        return team;
    }

    @Transactional
    public void changeRole(Long teamId, Long userId, Long memberUserId, TeamRole role) {
        accessGuard.requireTeamAdmin(userId, teamId);
        TeamMember m = teamMemberRepository.findByTeamIdAndUserId(teamId, memberUserId).orElseThrow(() -> ApiException.notFound("Member"));
        if (m.getRole() == TeamRole.ADMIN && role != TeamRole.ADMIN && teamMemberRepository.countByTeamIdAndRole(teamId, TeamRole.ADMIN) <= 1) {
            throw ApiException.badRequest("A team must keep at least one admin");
        }
        TeamRole old = m.getRole();
        m.setRole(role);
        auditService.record(teamId, userId, AuditAction.MEMBER_ROLE_CHANGED, TargetType.MEMBER, memberUserId,
                Json.map("from", old.name(), "to", role.name()));
    }

    @Transactional
    public void removeMember(Long teamId, Long userId, Long memberUserId) {
        if (!userId.equals(memberUserId)) {
            accessGuard.requireTeamAdmin(userId, teamId);
        }
        TeamMember m = teamMemberRepository.findByTeamIdAndUserId(teamId, memberUserId).orElseThrow(() -> ApiException.notFound("Member"));
        if (m.getRole() == TeamRole.ADMIN && teamMemberRepository.countByTeamIdAndRole(teamId, TeamRole.ADMIN) <= 1) {
            throw ApiException.badRequest("A team must keep at least one admin");
        }
        int removed = 0;
        for (Workspace ws : workspaceRepository.findByTeamIdOrderByNameAsc(teamId)) {
            Optional<WorkspaceMember> wm = workspaceMemberRepository.findByWorkspaceIdAndUserId(ws.getId(), memberUserId);
            if (wm.isPresent()) {
                workspaceMemberRepository.delete(wm.get());
                removed++;
            }
        }
        teamMemberRepository.delete(m);
        auditService.record(teamId, userId, AuditAction.MEMBER_REMOVED, TargetType.MEMBER, memberUserId, Json.map("workspaces", removed));
    }

    @Transactional
    public Map<String, Object> invite(Long teamId, Long userId, Long platformId, String login, TeamRole role) {
        accessGuard.requireTeamAdmin(userId, teamId);
        if (login == null || login.isBlank()) {
            throw ApiException.badRequest("Login is required");
        }
        String token = cryptoService.randomToken();
        TeamInvite invite = new TeamInvite();
        invite.setTeamId(teamId);
        invite.setPlatformId(platformId);
        invite.setLogin(login.trim());
        invite.setRole(role == null ? TeamRole.MEMBER : role);
        invite.setTokenHash(CryptoService.sha256Hex(token));
        invite.setInvitedBy(userId);
        invite.setExpiresAt(Instant.now().plus(Duration.ofDays(14)));
        try {
            teamInviteRepository.saveAndFlush(invite);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw ApiException.conflict("There is already a pending invite for " + login);
        }
        // already registered? add immediately
        connectionRepository.findAll().stream()
                .filter(c -> c.getPlatformId().equals(platformId) && c.getLogin().equalsIgnoreCase(login.trim()))
                .findFirst()
                .ifPresent(c -> accept(invite, c.getUserId()));
        auditService.record(teamId, userId, AuditAction.MEMBER_INVITED, TargetType.TEAM, teamId, Json.map("login", login, "role", invite.getRole().name()));
        return Json.map("invite", invite, "acceptPath", "/api/invites/" + token + "/accept");
    }

    @Transactional
    public void revokeInvite(Long teamId, Long userId, Long inviteId) {
        accessGuard.requireTeamAdmin(userId, teamId);
        TeamInvite invite = teamInviteRepository.findById(inviteId).filter(i -> i.getTeamId().equals(teamId))
                .orElseThrow(() -> ApiException.notFound("Invite"));
        invite.setStatus(InviteStatus.REVOKED);
        auditService.record(teamId, userId, AuditAction.INVITE_REVOKED, TargetType.TEAM, teamId, Json.map("login", invite.getLogin()));
    }

    @Transactional
    public Long acceptByToken(String token, Long userId) {
        TeamInvite invite = teamInviteRepository.findByTokenHash(CryptoService.sha256Hex(token))
                .orElseThrow(() -> ApiException.notFound("Invite"));
        if (invite.getStatus() != InviteStatus.PENDING || invite.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest("This invite is no longer valid");
        }
        accept(invite, userId);
        return invite.getTeamId();
    }

    private void accept(TeamInvite invite, Long userId) {
        if (teamMemberRepository.findByTeamIdAndUserId(invite.getTeamId(), userId).isEmpty()) {
            TeamMember m = new TeamMember();
            m.setTeamId(invite.getTeamId());
            m.setUserId(userId);
            m.setRole(invite.getRole());
            teamMemberRepository.save(m);
            auditService.record(invite.getTeamId(), userId, AuditAction.MEMBER_JOINED, TargetType.MEMBER, userId, Json.map("login", invite.getLogin()));
        }
        invite.setStatus(InviteStatus.ACCEPTED);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> audit(Long teamId, Long userId, int page) {
        accessGuard.requireTeamAdmin(userId, teamId);
        return auditLogRepository.findByTeamIdOrderByCreatedAtDesc(teamId, PageRequest.of(Math.max(0, page), 50)).getContent();
    }

    List<Map<String, Object>> members(Long teamId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (TeamMember m : teamMemberRepository.findByTeamId(teamId)) {
            userRepository.findById(m.getUserId()).ifPresent(u -> out.add(Json.map(
                    "userId", u.getId(), "name", u.getName(), "avatarUrl", u.getAvatarUrl(), "role", m.getRole(),
                    "logins", connectionRepository.findByUserId(u.getId()).stream().map(UserConnection::getLogin).toList())));
        }
        return out;
    }
}
