package com.aireviewer.web;

import com.aireviewer.common.enums.TeamRole;
import com.aireviewer.domain.AuditLog;
import com.aireviewer.domain.Team;
import com.aireviewer.domain.Workspace;
import com.aireviewer.security.AppPrincipal;
import com.aireviewer.team.TeamService;
import com.aireviewer.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TeamController {

    private final TeamService teamService;
    private final WorkspaceService workspaceService;

    public record NameRequest(String name, String description) {
    }

    public record RoleRequest(TeamRole role) {
    }

    public record InviteRequest(Long platformId, String login, TeamRole role) {
    }

    @GetMapping("/teams/{teamId}")
    public Map<String, Object> get(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId) {
        return teamService.get(teamId, me.getUserId());
    }

    @PutMapping("/teams/{teamId}")
    public Team rename(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId, @RequestBody NameRequest req) {
        return teamService.rename(teamId, me.getUserId(), req.name());
    }

    @PutMapping("/teams/{teamId}/members/{userId}")
    public void changeRole(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId, @PathVariable Long userId, @RequestBody RoleRequest req) {
        teamService.changeRole(teamId, me.getUserId(), userId, req.role());
    }

    @DeleteMapping("/teams/{teamId}/members/{userId}")
    public void remove(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId, @PathVariable Long userId) {
        teamService.removeMember(teamId, me.getUserId(), userId);
    }

    @PostMapping("/teams/{teamId}/invites")
    public Map<String, Object> invite(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId, @RequestBody InviteRequest req) {
        Long platformId = req.platformId() == null ? me.getPlatformId() : req.platformId();
        return teamService.invite(teamId, me.getUserId(), platformId, req.login(), req.role());
    }

    @DeleteMapping("/teams/{teamId}/invites/{inviteId}")
    public void revoke(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId, @PathVariable Long inviteId) {
        teamService.revokeInvite(teamId, me.getUserId(), inviteId);
    }

    @PostMapping("/invites/{token}/accept")
    public Map<String, Object> accept(@AuthenticationPrincipal AppPrincipal me, @PathVariable String token) {
        return Map.of("teamId", teamService.acceptByToken(token, me.getUserId()));
    }

    @GetMapping("/teams/{teamId}/audit")
    public List<AuditLog> audit(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId, @RequestParam(defaultValue = "0") int page) {
        return teamService.audit(teamId, me.getUserId(), page);
    }

    @GetMapping("/teams/{teamId}/workspaces")
    public List<Map<String, Object>> workspaces(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId) {
        return workspaceService.listForTeam(teamId, me.getUserId());
    }

    @PostMapping("/teams/{teamId}/workspaces")
    public Workspace createWorkspace(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long teamId, @RequestBody NameRequest req) {
        return workspaceService.create(teamId, me.getUserId(), req.name(), req.description());
    }
}
