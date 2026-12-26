package com.aireviewer.web;

import com.aireviewer.common.enums.WorkspaceRole;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.Workspace;
import com.aireviewer.scm.ScmModels.ScmRepo;
import com.aireviewer.security.AppPrincipal;
import com.aireviewer.sync.SyncService;
import com.aireviewer.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final SyncService syncService;

    public record MemberRequest(Long userId, WorkspaceRole role) {
    }

    public record AddRepoRequest(Long platformId, String fullName) {
    }

    public record SyncRequest(List<Long> repoIds) {
    }

    @GetMapping
    public Map<String, Object> get(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId) {
        return workspaceService.get(workspaceId, me.getUserId());
    }

    @PutMapping
    public Workspace update(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId, @RequestBody TeamController.NameRequest req) {
        return workspaceService.update(workspaceId, me.getUserId(), req.name(), req.description());
    }

    @DeleteMapping
    public void delete(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId) {
        workspaceService.delete(workspaceId, me.getUserId());
    }

    @PostMapping("/members")
    public void addMember(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId, @RequestBody MemberRequest req) {
        workspaceService.addMember(workspaceId, me.getUserId(), req.userId(), req.role());
    }

    @DeleteMapping("/members/{userId}")
    public void removeMember(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId, @PathVariable Long userId) {
        workspaceService.removeMember(workspaceId, me.getUserId(), userId);
    }

    @GetMapping("/available-repos")
    public List<ScmRepo> available(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId,
                                   @RequestParam(required = false) Long platformId) {
        return workspaceService.availableRepos(workspaceId, me.getUserId(), platformId == null ? me.getPlatformId() : platformId);
    }

    @PostMapping("/repos")
    public CodeRepo addRepo(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId, @RequestBody AddRepoRequest req) {
        return workspaceService.addRepo(workspaceId, me.getUserId(), req.platformId() == null ? me.getPlatformId() : req.platformId(), req.fullName());
    }

    @PostMapping("/sync")
    public Map<String, Object> sync(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId, @RequestBody(required = false) SyncRequest req) {
        return syncService.start(workspaceId, me.getUserId(), req == null ? null : req.repoIds());
    }

    @GetMapping("/sync")
    public List<Map<String, Object>> syncHistory(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long workspaceId) {
        return syncService.history(workspaceId, me.getUserId());
    }
}
