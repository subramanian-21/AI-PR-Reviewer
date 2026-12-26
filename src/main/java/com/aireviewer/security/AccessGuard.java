package com.aireviewer.security;

import com.aireviewer.common.enums.TeamRole;
import com.aireviewer.common.enums.WorkspaceRole;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.TeamMember;
import com.aireviewer.domain.User;
import com.aireviewer.domain.Workspace;
import com.aireviewer.domain.WorkspaceMember;
import com.aireviewer.domain.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Single place for permission rules:
 * team ADMIN = workspace ADMIN in every workspace of the team;
 * team MEMBER = the role in workspace_members, or no access.
 */
@Component
@RequiredArgsConstructor
public class AccessGuard {

    private final TeamMemberRepository teamMemberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final CodeRepoRepository codeRepoRepository;
    private final UserRepository userRepository;

    public void requireSystemAdmin(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.forbidden("Unknown user"));
        if (!user.isSystemAdmin()) {
            throw ApiException.forbidden("System admin only");
        }
    }

    public Optional<TeamRole> teamRole(Long userId, Long teamId) {
        return teamMemberRepository.findByTeamIdAndUserId(teamId, userId).map(TeamMember::getRole);
    }

    public TeamRole requireTeamMember(Long userId, Long teamId) {
        return teamRole(userId, teamId).orElseThrow(() -> ApiException.forbidden("You are not a member of this team"));
    }

    public void requireTeamAdmin(Long userId, Long teamId) {
        if (requireTeamMember(userId, teamId) != TeamRole.ADMIN) {
            throw ApiException.forbidden("Team admin only");
        }
    }

    public Optional<WorkspaceRole> workspaceRole(Long userId, Workspace workspace) {
        Optional<TeamRole> teamRole = teamRole(userId, workspace.getTeamId());
        if (teamRole.isEmpty()) {
            return Optional.empty();
        }
        if (teamRole.get() == TeamRole.ADMIN) {
            return Optional.of(WorkspaceRole.ADMIN);
        }
        return workspaceMemberRepository.findByWorkspaceIdAndUserId(workspace.getId(), userId).map(WorkspaceMember::getRole);
    }

    public Workspace requireWorkspaceMember(Long userId, Long workspaceId) {
        Workspace ws = workspaceRepository.findById(workspaceId).orElseThrow(() -> ApiException.notFound("Workspace"));
        if (workspaceRole(userId, ws).isEmpty()) {
            throw ApiException.forbidden("You are not a member of this workspace");
        }
        return ws;
    }

    public Workspace requireWorkspaceAdmin(Long userId, Long workspaceId) {
        Workspace ws = workspaceRepository.findById(workspaceId).orElseThrow(() -> ApiException.notFound("Workspace"));
        if (workspaceRole(userId, ws).orElse(null) != WorkspaceRole.ADMIN) {
            throw ApiException.forbidden("Workspace admin only");
        }
        return ws;
    }

    public CodeRepo requireRepoMember(Long userId, Long repoId) {
        CodeRepo repo = codeRepoRepository.findById(repoId).orElseThrow(() -> ApiException.notFound("Repo"));
        requireWorkspaceMember(userId, repo.getWorkspaceId());
        return repo;
    }

    public CodeRepo requireRepoAdmin(Long userId, Long repoId) {
        CodeRepo repo = codeRepoRepository.findById(repoId).orElseThrow(() -> ApiException.notFound("Repo"));
        requireWorkspaceAdmin(userId, repo.getWorkspaceId());
        return repo;
    }

    public boolean isRepoAdmin(Long userId, CodeRepo repo) {
        Workspace ws = workspaceRepository.findById(repo.getWorkspaceId()).orElse(null);
        return ws != null && workspaceRole(userId, ws).orElse(null) == WorkspaceRole.ADMIN;
    }

    public Long teamIdOfRepo(CodeRepo repo) {
        return teamIdOfWorkspace(repo.getWorkspaceId());
    }

    public Long teamIdOfWorkspace(Long workspaceId) {
        return workspaceRepository.findById(workspaceId).map(Workspace::getTeamId).orElse(null);
    }

    /** Everyone who can approve docs in a workspace: team admins + workspace admins. */
    public Set<Long> workspaceAdmins(Long workspaceId) {
        Set<Long> ids = new LinkedHashSet<>();
        workspaceRepository.findById(workspaceId).ifPresent(ws ->
                teamMemberRepository.findByTeamIdAndRole(ws.getTeamId(), TeamRole.ADMIN).forEach(m -> ids.add(m.getUserId())));
        workspaceMemberRepository.findByWorkspaceIdAndRole(workspaceId, WorkspaceRole.ADMIN).forEach(m -> ids.add(m.getUserId()));
        return ids;
    }
}
