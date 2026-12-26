package com.aireviewer.workspace;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.enums.*;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.util.Json;
import com.aireviewer.doc.DocService;
import com.aireviewer.doc.DraftService;
import com.aireviewer.domain.*;
import com.aireviewer.domain.repository.*;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import com.aireviewer.scm.ScmModels.ScmRepo;
import com.aireviewer.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private static final Logger LOGGER = Logger.getLogger(WorkspaceService.class.getName());

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final UserRepository userRepository;
    private final UserConnectionRepository connectionRepository;
    private final CodeRepoRepository codeRepoRepository;
    private final DocDraftRepository draftRepository;
    private final PlatformRepository platformRepository;
    private final AccessGuard accessGuard;
    private final AuditService auditService;
    private final ScmClientFactory scmClientFactory;
    private final DocService docService;

    public record RepoSettings(String docBranch, String docPath, DocApproveAction approveAction, DocManagedBy managedBy) {
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listForTeam(Long teamId, Long userId) {
        TeamRole role = accessGuard.requireTeamMember(userId, teamId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Workspace ws : workspaceRepository.findByTeamIdOrderByNameAsc(teamId)) {
            Optional<WorkspaceRole> wsRole = role == TeamRole.ADMIN ? Optional.of(WorkspaceRole.ADMIN)
                    : workspaceMemberRepository.findByWorkspaceIdAndUserId(ws.getId(), userId).map(WorkspaceMember::getRole);
            wsRole.ifPresent(r -> out.add(Json.map("workspace", ws, "myRole", r,
                    "repoCount", codeRepoRepository.findByWorkspaceIdOrderByFullNameAsc(ws.getId()).size())));
        }
        return out;
    }

    @Transactional
    public Workspace create(Long teamId, Long userId, String name, String description) {
        accessGuard.requireTeamAdmin(userId, teamId);
        if (name == null || name.isBlank()) {
            throw ApiException.badRequest("Name is required");
        }
        if (workspaceRepository.existsByTeamIdAndNameIgnoreCase(teamId, name.trim())) {
            throw ApiException.conflict("A workspace with this name already exists");
        }
        Workspace ws = new Workspace();
        ws.setTeamId(teamId);
        ws.setName(name.trim());
        ws.setDescription(description);
        ws.setCreatedBy(userId);
        ws = workspaceRepository.save(ws);
        auditService.record(teamId, userId, AuditAction.WORKSPACE_CREATED, TargetType.WORKSPACE, ws.getId(), Json.map("name", ws.getName()));
        return ws;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(Long workspaceId, Long userId) {
        Workspace ws = accessGuard.requireWorkspaceMember(userId, workspaceId);
        WorkspaceRole myRole = accessGuard.workspaceRole(userId, ws).orElseThrow();
        List<CodeRepo> repos = codeRepoRepository.findByWorkspaceIdOrderByFullNameAsc(workspaceId);
        List<Long> repoIds = repos.stream().map(CodeRepo::getId).toList();
        List<DocDraft> drafts = repoIds.isEmpty() ? List.of()
                : draftRepository.findByRepoIdInAndStatusInOrderByUpdatedAtDesc(repoIds, DraftService.ACTIVE);
        return Json.map("workspace", ws, "myRole", myRole, "members", members(ws), "repos", repos, "drafts", drafts);
    }

    @Transactional
    public Workspace update(Long workspaceId, Long userId, String name, String description) {
        Workspace ws = accessGuard.requireWorkspaceAdmin(userId, workspaceId);
        if (name != null && !name.isBlank()) {
            ws.setName(name.trim());
        }
        if (description != null) {
            ws.setDescription(description);
        }
        auditService.record(ws.getTeamId(), userId, AuditAction.WORKSPACE_UPDATED, TargetType.WORKSPACE, ws.getId(), Json.map("name", ws.getName()));
        return ws;
    }

    @Transactional
    public void delete(Long workspaceId, Long userId) {
        Workspace ws = workspaceRepository.findById(workspaceId).orElseThrow(() -> ApiException.notFound("Workspace"));
        accessGuard.requireTeamAdmin(userId, ws.getTeamId());
        int repos = codeRepoRepository.findByWorkspaceIdOrderByFullNameAsc(workspaceId).size();
        workspaceRepository.delete(ws);
        auditService.record(ws.getTeamId(), userId, AuditAction.WORKSPACE_DELETED, TargetType.WORKSPACE, workspaceId,
                Json.map("name", ws.getName(), "repos", repos));
    }

    @Transactional
    public void addMember(Long workspaceId, Long userId, Long memberUserId, WorkspaceRole role) {
        Workspace ws = accessGuard.requireWorkspaceAdmin(userId, workspaceId);
        if (teamMemberRepository.findByTeamIdAndUserId(ws.getTeamId(), memberUserId).isEmpty()) {
            throw ApiException.badRequest("Only team members can be added to a workspace");
        }
        WorkspaceMember m = workspaceMemberRepository.findByWorkspaceIdAndUserId(workspaceId, memberUserId).orElse(null);
        boolean existed = m != null;
        if (m == null) {
            m = new WorkspaceMember();
            m.setWorkspaceId(workspaceId);
            m.setUserId(memberUserId);
            m.setAddedBy(userId);
        }
        WorkspaceRole old = m.getRole();
        m.setRole(role == null ? WorkspaceRole.MEMBER : role);
        workspaceMemberRepository.save(m);
        auditService.record(ws.getTeamId(), userId, existed ? AuditAction.WS_MEMBER_ROLE_CHANGED : AuditAction.WS_MEMBER_ADDED,
                TargetType.MEMBER, memberUserId, Json.map("workspace", ws.getName(), "from", existed ? old.name() : null, "role", m.getRole().name()));
    }

    @Transactional
    public void removeMember(Long workspaceId, Long userId, Long memberUserId) {
        Workspace ws = accessGuard.requireWorkspaceAdmin(userId, workspaceId);
        WorkspaceMember m = workspaceMemberRepository.findByWorkspaceIdAndUserId(workspaceId, memberUserId)
                .orElseThrow(() -> ApiException.notFound("Workspace member"));
        workspaceMemberRepository.delete(m);
        auditService.record(ws.getTeamId(), userId, AuditAction.WS_MEMBER_REMOVED, TargetType.MEMBER, memberUserId, Json.map("workspace", ws.getName()));
    }

    /** Repos the current user can see on a platform, for the "add repo" picker. */
    public List<ScmRepo> availableRepos(Long workspaceId, Long userId, Long platformId) {
        accessGuard.requireWorkspaceAdmin(userId, workspaceId);
        return scmClientFactory.forUser(userId, platformId).listRepos();
    }

    public CodeRepo addRepo(Long workspaceId, Long userId, Long platformId, String fullName) {
        Workspace ws = accessGuard.requireWorkspaceAdmin(userId, workspaceId);
        platformRepository.findById(platformId).filter(Platform::isEnabled).orElseThrow(() -> ApiException.badRequest("Platform not available"));
        UserConnection connection = connectionRepository.findByUserIdAndPlatformId(userId, platformId)
                .orElseThrow(() -> ApiException.forbidden("Sign in with this platform first"));
        ScmClient client = scmClientFactory.forConnection(connection);
        ScmRepo scmRepo = client.getRepo(fullName);
        if (scmRepo == null) {
            throw ApiException.notFound("Repository " + fullName + " (or you have no access)");
        }
        if (codeRepoRepository.existsByWorkspaceIdAndPlatformIdAndExternalRepoId(workspaceId, platformId, scmRepo.externalId())) {
            throw ApiException.conflict("Repo already in this workspace");
        }
        CodeRepo repo = new CodeRepo();
        repo.setWorkspaceId(workspaceId);
        repo.setPlatformId(platformId);
        repo.setConnectionId(connection.getId());
        repo.setAddedBy(userId);
        repo.setExternalRepoId(scmRepo.externalId());
        repo.setFullName(scmRepo.fullName());
        repo.setDefaultBranch(scmRepo.defaultBranch());
        repo.setLanguage(scmRepo.language());
        repo = codeRepoRepository.save(repo);
        auditService.record(ws.getTeamId(), userId, AuditAction.REPO_ADDED, TargetType.REPO, repo.getId(), Json.map("repo", repo.getFullName()));
        try {
            docService.refreshWith(client, repo);
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Initial doc detection failed for {0}: {1}", new String[]{repo.getFullName(), e.getMessage()});
        }
        return codeRepoRepository.findById(repo.getId()).orElse(repo);
    }

    @Transactional
    public void removeRepo(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoAdmin(userId, repoId);
        codeRepoRepository.delete(repo);
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, AuditAction.REPO_REMOVED, TargetType.REPO, repoId, Json.map("repo", repo.getFullName()));
    }

    @Transactional
    public CodeRepo updateSettings(Long repoId, Long userId, RepoSettings s) {
        CodeRepo repo = accessGuard.requireRepoAdmin(userId, repoId);
        Map<String, Object> before = Json.map("docBranch", repo.getDocBranch(), "docPath", repo.getDocPath(),
                "approveAction", repo.getDocApproveAction(), "managedBy", repo.getDocManagedBy());
        repo.setDocBranch(s.docBranch() == null || s.docBranch().isBlank() ? null : s.docBranch().trim());
        if (s.docPath() != null && !s.docPath().isBlank()) {
            if (s.docPath().contains("..")) {
                throw ApiException.badRequest("Invalid doc path");
            }
            repo.setDocPath(s.docPath().trim());
        }
        if (s.approveAction() != null) {
            repo.setDocApproveAction(s.approveAction());
        }
        if (s.managedBy() != null) {
            repo.setDocManagedBy(s.managedBy());
        }
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, AuditAction.DOC_SETTINGS_CHANGED, TargetType.REPO, repoId,
                Json.map("before", before, "after", Json.map("docBranch", repo.getDocBranch(), "docPath", repo.getDocPath(),
                        "approveAction", repo.getDocApproveAction(), "managedBy", repo.getDocManagedBy())));
        return repo;
    }

    @Transactional
    public CodeRepo reconnect(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        UserConnection connection = connectionRepository.findByUserIdAndPlatformId(userId, repo.getPlatformId())
                .orElseThrow(() -> ApiException.forbidden("Sign in with this platform first"));
        if (scmClientFactory.forConnection(connection).getRepo(repo.getFullName()) == null) {
            throw ApiException.forbidden("Your account cannot access " + repo.getFullName());
        }
        Long old = repo.getConnectionId();
        repo.setConnectionId(connection.getId());
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, AuditAction.REPO_RECONNECTED, TargetType.REPO, repoId,
                Json.map("oldConnection", old, "newConnection", connection.getId()));
        return repo;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> repoDetail(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        return Json.map("repo", repo, "canAdmin", accessGuard.isRepoAdmin(userId, repo),
                "activeDraft", draftRepository.findFirstByRepoIdAndStatusIn(repoId, DraftService.ACTIVE).orElse(null),
                "recentDrafts", draftRepository.findTop10ByRepoIdOrderByCreatedAtDesc(repoId));
    }

    public List<Map<String, Object>> pulls(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        ScmClient client = scmClientFactory.forUserOrRepo(userId, repo);
        List<Map<String, Object>> out = new ArrayList<>();
        client.listOpenPulls(repo.getFullName()).forEach(p -> out.add(Json.map("number", p.number(), "title", p.title(), "author", p.author(),
                "baseRef", p.baseRef(), "headRef", p.headRef(), "headSha", p.headSha(), "url", p.url(), "updatedAt", p.updatedAt(), "draft", p.draft())));
        return out;
    }

    private List<Map<String, Object>> members(Workspace ws) {
        List<Map<String, Object>> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        teamMemberRepository.findByTeamIdAndRole(ws.getTeamId(), TeamRole.ADMIN).forEach(tm -> {
            seen.add(tm.getUserId());
            userRepository.findById(tm.getUserId()).ifPresent(u -> out.add(Json.map("userId", u.getId(), "name", u.getName(),
                    "avatarUrl", u.getAvatarUrl(), "role", WorkspaceRole.ADMIN, "viaTeamAdmin", true)));
        });
        for (WorkspaceMember m : workspaceMemberRepository.findByWorkspaceId(ws.getId())) {
            if (seen.add(m.getUserId())) {
                userRepository.findById(m.getUserId()).ifPresent(u -> out.add(Json.map("userId", u.getId(), "name", u.getName(),
                        "avatarUrl", u.getAvatarUrl(), "role", m.getRole(), "viaTeamAdmin", false)));
            }
        }
        return out;
    }
}
