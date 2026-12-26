package com.aireviewer.sync;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.enums.*;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.jobs.JobContext;
import com.aireviewer.common.jobs.JobService;
import com.aireviewer.common.notify.NotificationService;
import com.aireviewer.common.util.Glob;
import com.aireviewer.common.util.Json;
import com.aireviewer.doc.*;
import com.aireviewer.domain.*;
import com.aireviewer.domain.repository.*;
import com.aireviewer.llm.LlmModels.DocContent;
import com.aireviewer.llm.LlmService;
import com.aireviewer.llm.Prompts;
import com.aireviewer.llm.TokenUsage;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import com.aireviewer.scm.ScmException;
import com.aireviewer.scm.ScmModels.ScmCompare;
import com.aireviewer.scm.ScmModels.ScmFile;
import com.aireviewer.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Brings docs up to date with the code: per repo, compare last_synced_sha..HEAD.
 * No architecture change -> bump the SHA. Architecture change -> AI drafts updates of only the affected docs,
 * which an admin reviews like any other draft.
 */
@Service
@RequiredArgsConstructor
public class SyncService {

    private static final Logger LOGGER = Logger.getLogger(SyncService.class.getName());
    private static final int MAX_PATCH_CHARS = 30_000;
    private static final int MAX_DOCS_TO_UPDATE = 6;

    private final AccessGuard accessGuard;
    private final JobService jobService;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final ScmClientFactory scmClientFactory;
    private final DocService docService;
    private final DocIndexer docIndexer;
    private final DocReader docReader;
    private final DraftService draftService;
    private final ArchChangeDetector archChangeDetector;
    private final LlmService llmService;
    private final CodeRepoRepository codeRepoRepository;
    private final DesignDocRepository designDocRepository;
    private final SyncRunRepository syncRunRepository;
    private final SyncRunRepoRepository syncRunRepoRepository;

    public record RepoSyncOutcome(SyncRepoResult result, Map<String, String> draftedFiles, ArchChangeDetector.ArchChanges changes) {
    }

    @Transactional
    public Map<String, Object> start(Long workspaceId, Long userId, List<Long> repoIds) {
        Workspace ws = accessGuard.requireWorkspaceMember(userId, workspaceId);
        List<CodeRepo> repos = codeRepoRepository.findByWorkspaceIdOrderByFullNameAsc(workspaceId);
        boolean selected = repoIds != null && !repoIds.isEmpty();
        if (selected) {
            Set<Long> wanted = new HashSet<>(repoIds);
            repos = repos.stream().filter(r -> wanted.contains(r.getId())).toList();
        }
        if (repos.isEmpty()) {
            throw ApiException.badRequest("No repos to sync");
        }
        SyncRun run = new SyncRun();
        run.setWorkspaceId(workspaceId);
        run.setTriggeredBy(userId);
        run.setScope(selected ? SyncScope.SELECTED : SyncScope.ALL);
        run = syncRunRepository.save(run);
        for (CodeRepo r : repos) {
            SyncRunRepo srr = new SyncRunRepo();
            srr.setSyncRunId(run.getId());
            srr.setRepoId(r.getId());
            srr.setFromSha(r.getDocSyncedSha());
            syncRunRepoRepository.save(srr);
        }
        auditService.record(ws.getTeamId(), userId, AuditAction.SYNC_STARTED, TargetType.SYNC_RUN, run.getId(),
                Json.map("workspace", ws.getName(), "repos", repos.size(), "scope", run.getScope().name()));
        Long runId = run.getId();
        Job job = jobService.submit(JobType.SYNC, TargetType.SYNC_RUN, runId, userId, ctx -> runSync(runId, userId, ctx));
        return Json.map("syncRun", run, "job", job);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> history(Long workspaceId, Long userId) {
        accessGuard.requireWorkspaceMember(userId, workspaceId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (SyncRun run : syncRunRepository.findTop10ByWorkspaceIdOrderByCreatedAtDesc(workspaceId)) {
            out.add(Json.map("run", run, "repos", syncRunRepoRepository.findBySyncRunId(run.getId())));
        }
        return out;
    }

    void runSync(Long runId, Long userId, JobContext ctx) {
        SyncRun run = syncRunRepository.findById(runId).orElseThrow();
        List<SyncRunRepo> items = syncRunRepoRepository.findBySyncRunId(runId);
        boolean anyDraft = false;
        boolean anyFailed = false;
        int i = 0;
        for (SyncRunRepo item : items) {
            ctx.progress(5 + 90 * i++ / Math.max(1, items.size()), "Syncing repo " + i + " of " + items.size());
            CodeRepo repo = codeRepoRepository.findById(item.getRepoId()).orElse(null);
            if (repo == null) {
                item.setResult(SyncRepoResult.SKIPPED);
                syncRunRepoRepository.save(item);
                continue;
            }
            try {
                RepoSyncOutcome outcome = syncRepo(repo, userId);
                CodeRepo fresh = codeRepoRepository.findById(repo.getId()).orElse(repo);
                item.setResult(outcome.result());
                item.setToSha(fresh.getHeadSha());
                item.setArchChanges(outcome.changes() == null ? null : outcome.changes().toMap());
                anyDraft |= outcome.result() == SyncRepoResult.DRAFTED;
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "Sync failed for {0}: {1}", new String[]{repo.getFullName(), e.getMessage()});
                item.setResult(SyncRepoResult.FAILED);
                item.setError(Json.truncate(e.getMessage(), 1000));
                anyFailed = true;
            }
            syncRunRepoRepository.save(item);
        }
        run.setStatus(anyDraft ? SyncStatus.AWAITING_REVIEW : anyFailed && items.size() == 1 ? SyncStatus.FAILED : SyncStatus.DONE);
        run.setFinishedAt(Instant.now());
        syncRunRepository.save(run);
        Long teamId = accessGuard.teamIdOfWorkspace(run.getWorkspaceId());
        auditService.record(teamId, userId, AuditAction.SYNC_COMPLETED, TargetType.SYNC_RUN, runId,
                Json.map("status", run.getStatus().name()));
        notificationService.notify(List.of(userId), NotificationType.SYNC_DONE, "Docs sync finished",
                anyDraft ? "Some docs need an update; drafts are waiting for admin review." : "Docs are up to date.",
                "#/ws/" + run.getWorkspaceId());
    }

    /** Syncs one repo. Also used by "Sync & review". */
    public RepoSyncOutcome syncRepo(CodeRepo repo, Long userId) {
        ScmClient client = scmClientFactory.forRepo(repo);
        docService.refreshWith(client, repo);
        CodeRepo r = codeRepoRepository.findById(repo.getId()).orElseThrow();
        if (!docIndexer.hasBaseDocs(r.getId())) {
            return new RepoSyncOutcome(SyncRepoResult.SKIPPED, Map.of(), null);
        }
        String head = r.getHeadSha();
        String synced = r.getDocSyncedSha();
        if (head == null || head.equals(synced)) {
            return new RepoSyncOutcome(SyncRepoResult.UP_TO_DATE, Map.of(), null);
        }
        if (draftService.active(r.getId()).isPresent()) {
            throw new IllegalStateException("A docs draft is already open for this repo; finish it first");
        }
        List<DesignDoc> docs = designDocRepository.findByRepoIdOrderByPathAsc(r.getId());
        if (synced == null) {
            bumpSha(client, r, docs, head, userId);
            return new RepoSyncOutcome(SyncRepoResult.SHA_BUMPED, Map.of(), null);
        }
        ScmCompare compare = client.compare(r.getFullName(), synced, head);
        ArchChangeDetector.ArchChanges changes = archChangeDetector.detect(client, r, synced, head, compare.files(), docs);
        if (changes.isEmpty()) {
            bumpSha(client, r, docs, head, userId);
            return new RepoSyncOutcome(SyncRepoResult.SHA_BUMPED, Map.of(), changes);
        }
        Map<String, String> drafted = draftUpdates(client, r, docs, compare.files(), changes, head, userId);
        return new RepoSyncOutcome(drafted.isEmpty() ? SyncRepoResult.SHA_BUMPED : SyncRepoResult.DRAFTED, drafted, changes);
    }

    private Map<String, String> draftUpdates(ScmClient client, CodeRepo repo, List<DesignDoc> docs, List<ScmFile> files,
                                             ArchChangeDetector.ArchChanges changes, String head, Long userId) {
        Set<String> affected = new LinkedHashSet<>();
        for (DesignDoc d : docs) {
            List<String> covers = d.getCovers() == null ? List.of() : Arrays.asList(d.getCovers());
            if (Glob.isSpecific(covers) && changes.changedPaths().stream().anyMatch(p -> Glob.matchesAny(covers, p))) {
                affected.add(d.getPath());
            }
        }
        if (changes.touchesContracts() || !changes.uncoveredPaths().isEmpty() || !changes.buildFiles().isEmpty()) {
            affected.add(DocLayout.ARCHITECTURE);
        }
        if (!changes.uncoveredPaths().isEmpty()) {
            affected.add(DocLayout.CODE_STRUCTURE);
        }
        StringBuilder patches = new StringBuilder();
        for (ScmFile f : files) {
            if (f.patch() != null && !f.path().startsWith(repo.docPrefix()) && patches.length() < MAX_PATCH_CHARS) {
                patches.append("--- ").append(f.path()).append(" (").append(f.status()).append(")\n").append(Json.truncate(f.patch(), 4000)).append('\n');
            }
        }
        TokenUsage usage = new TokenUsage();
        Map<String, String> updated = new LinkedHashMap<>();
        Map<String, String> current = docReader.readMany(client, repo, affected.stream().limit(MAX_DOCS_TO_UPDATE).toList());
        for (Map.Entry<String, String> e : current.entrySet()) {
            FrontMatter.Parsed parsed = FrontMatter.parse(e.getValue());
            String prompt = Prompts.DOC_SYNC_TASK + "\n\nARCHITECTURE CHANGES\n" + changes.describe()
                    + "\nDIFF\n" + patches + "\n\nCURRENT DOC (" + e.getKey() + ")\n" + parsed.body();
            DocContent content = llmService.json(Prompts.DOC_WRITER_SYSTEM, prompt, DocContent.class, usage);
            Map<String, Object> meta = parsed.meta();
            applyContractChanges(meta, e.getKey(), changes);
            meta.put("last_synced_sha", head);
            if (content.rules() != null && !content.rules().isEmpty()) {
                meta.put("rules", content.rules());
            }
            updated.put(e.getKey(), LockedSections.restore(e.getValue(), FrontMatter.write(meta, content.body())));
        }
        // every remaining doc only moves its sha
        if (!updated.containsKey(DocLayout.ARCHITECTURE)) {
            String overview = docReader.readOne(client, repo, DocLayout.ARCHITECTURE);
            if (overview != null) {
                Map<String, Object> meta = FrontMatter.parse(overview).meta();
                meta.put("last_synced_sha", head);
                updated.put(DocLayout.ARCHITECTURE, FrontMatter.withMeta(overview, meta));
            }
        }
        draftService.saveGenerated(repo.getId(), userId, DraftSource.SYNC, RevisionChangeType.SYNC_UPDATE,
                "Sync to " + head + ": " + changes.describe().replace('\n', ' ').trim(), updated, List.of(), true);
        return updated;
    }

    private static void applyContractChanges(Map<String, Object> meta, String path, ArchChangeDetector.ArchChanges changes) {
        if (!DocLayout.ARCHITECTURE.equals(path) && !meta.containsKey("provides") && !meta.containsKey("consumes")) {
            return;
        }
        if (DocLayout.ARCHITECTURE.equals(path) || meta.containsKey("provides")) {
            Set<String> provides = new TreeSet<>(Json.strings(meta.get("provides")));
            provides.removeAll(changes.removedEndpoints());
            if (DocLayout.ARCHITECTURE.equals(path)) {
                provides.addAll(changes.addedEndpoints());
            }
            meta.put("provides", new ArrayList<>(provides));
        }
        List<Map<String, Object>> consumes = new ArrayList<>(Json.maps(meta.get("consumes")));
        consumes.removeIf(c -> changes.removedConsumes().contains(Json.str(c.get("service")) + " " + Json.str(c.get("api"))));
        if (DocLayout.ARCHITECTURE.equals(path)) {
            for (String added : changes.addedConsumes()) {
                int space = added.indexOf(' ');
                consumes.add(Json.map("service", added.substring(0, space), "api", added.substring(space + 1)));
            }
        }
        meta.put("consumes", consumes);
    }

    /** No architecture change: move last_synced_sha. Commits it when possible, otherwise records it in the DB only. */
    private void bumpSha(ScmClient client, CodeRepo repo, List<DesignDoc> docs, String head, Long userId) {
        String overview = docReader.readOne(client, repo, DocLayout.ARCHITECTURE);
        boolean committed = false;
        if (overview != null && repo.getDocManagedBy() == DocManagedBy.BOT) {
            Map<String, Object> meta = FrontMatter.parse(overview).meta();
            meta.put("last_synced_sha", head);
            try {
                String sha = client.commitFiles(repo.getFullName(), repo.effectiveDocBranch(),
                        Map.of(repo.docPrefix() + DocLayout.ARCHITECTURE, FrontMatter.withMeta(overview, meta)),
                        "docs(ai-review): docs in sync with " + head.substring(0, Math.min(7, head.length())), false);
                committed = true;
                codeRepoRepository.findById(repo.getId()).ifPresent(r -> {
                    r.setDocCommitSha(sha);
                    codeRepoRepository.save(r);
                });
            } catch (ScmException e) {
                LOGGER.log(Level.WARNING, "Could not commit sha bump for {0}: {1}", new String[]{repo.getFullName(), e.getMessage()});
            }
        }
        codeRepoRepository.findById(repo.getId()).ifPresent(r -> {
            r.setDocSyncedSha(head);
            r.setDocStatus(DocStatus.READY);
            codeRepoRepository.save(r);
        });
        LOGGER.log(Level.INFO, "Docs of {0} marked in sync with {1} (committed={2}, docs={3})",
                new String[]{repo.getFullName(), head, String.valueOf(committed), String.valueOf(docs.size())});
    }
}
