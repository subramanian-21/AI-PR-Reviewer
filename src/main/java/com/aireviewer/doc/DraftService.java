package com.aireviewer.doc;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.enums.*;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.notify.NotificationService;
import com.aireviewer.common.util.Glob;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.*;
import com.aireviewer.domain.repository.*;
import com.aireviewer.llm.LlmModels.DocContent;
import com.aireviewer.llm.LlmModels.FileUpdate;
import com.aireviewer.llm.LlmModels.FileUpdates;
import com.aireviewer.llm.LlmService;
import com.aireviewer.llm.Prompts;
import com.aireviewer.llm.TokenUsage;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import com.aireviewer.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.*;

/**
 * Draft lifecycle: revisions (generate / edit / AI instruction / gap answer / regenerate / rollback),
 * submit -> admin review -> approve & commit. Draft content lives in doc_draft_files until committed.
 */
@Service
@RequiredArgsConstructor
public class DraftService {

    public static final List<DraftStatus> ACTIVE = List.of(DraftStatus.OPEN, DraftStatus.IN_REVIEW, DraftStatus.CHANGES_REQUESTED);

    private final DocDraftRepository draftRepository;
    private final DocDraftRevisionRepository revisionRepository;
    private final DocDraftFileRepository fileRepository;
    private final DocDraftCommentRepository commentRepository;
    private final DocGapRepository gapRepository;
    private final DesignDocRepository designDocRepository;
    private final CodeRepoRepository codeRepoRepository;
    private final AccessGuard accessGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final ScmClientFactory scmClientFactory;
    private final DocReader docReader;
    private final DocPublisher docPublisher;
    private final DocIndexer docIndexer;
    private final LlmService llmService;
    private final TransactionTemplate tx;

    public record GapSeed(String docPath, GapType type, String question) {
    }

    public record Proposal(String path, String before, String after, boolean delete) {
    }

    public record ProposalResult(String summary, List<Proposal> files) {
    }

    // ================================================================== creation (generator / sync)

    @Transactional
    public DocDraft saveGenerated(Long repoId, Long userId, DraftSource source, RevisionChangeType changeType, String instruction,
                                  Map<String, String> files, List<GapSeed> gaps, boolean submitForReview) {
        CodeRepo repo = codeRepoRepository.findById(repoId).orElseThrow();
        DocDraft draft = draftRepository.findFirstByRepoIdAndStatusIn(repoId, ACTIVE).orElse(null);
        if (draft == null) {
            draft = new DocDraft();
            draft.setRepoId(repoId);
            draft.setCreatedBy(userId);
            draft.setSource(source);
            draft.setBaseDocCommitSha(repo.getDocCommitSha());
            draft = draftRepository.save(draft);
        }
        addRevision(draft, userId, changeType, instruction, files);
        for (GapSeed g : gaps) {
            DocGap gap = new DocGap();
            gap.setRepoId(repoId);
            gap.setDraftId(draft.getId());
            gap.setDocPath(g.docPath());
            gap.setType(g.type());
            gap.setQuestion(g.question());
            gapRepository.save(gap);
        }
        Long teamId = accessGuard.teamIdOfRepo(repo);
        if (submitForReview) {
            draft.setStatus(DraftStatus.IN_REVIEW);
            draft.setSubmittedAt(Instant.now());
            notificationService.notify(accessGuard.workspaceAdmins(repo.getWorkspaceId()), NotificationType.DRAFT_READY,
                    "Doc update ready for review: " + repo.getFullName(),
                    "Code changes affected the design docs; review the drafted update.", "#/draft/" + draft.getId());
        }
        if (source == DraftSource.GENERATE) {
            repo.setDocStatus(DocStatus.AWAITING_DOC_REVIEW);
            auditService.record(teamId, userId, AuditAction.DOC_GENERATED, TargetType.DRAFT, draft.getId(),
                    Json.map("repo", repo.getFullName(), "files", files.size()));
        } else if (repo.getDocStatus() == DocStatus.READY) {
            repo.setDocStatus(DocStatus.DOC_OUTDATED);
        }
        return draft;
    }

    // ================================================================== reads

    @Transactional(readOnly = true)
    public Map<String, Object> view(Long draftId, Long userId) {
        DocDraft d = load(draftId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, d.getRepoId());
        List<Map<String, Object>> files = new ArrayList<>();
        latest(d.getId(), d.getCurrentRev()).values().forEach(f ->
                files.add(Json.map("path", f.getPath(), "action", f.getAction(), "content", f.getContent(), "rev", f.getRev())));
        List<String> committed = designDocRepository.findByRepoIdOrderByPathAsc(repo.getId()).stream().map(DesignDoc::getPath).toList();
        return Json.map(
                "draft", d,
                "repo", Json.map("id", repo.getId(), "fullName", repo.getFullName(), "docBranch", repo.effectiveDocBranch(),
                        "docPath", repo.docPrefix(), "approveAction", repo.getDocApproveAction()),
                "files", files,
                "committedPaths", committed,
                "revisions", revisionRepository.findByDraftIdOrderByRevAsc(d.getId()),
                "comments", commentRepository.findByDraftIdOrderByCreatedAtAsc(d.getId()),
                "gaps", gapRepository.findByDraftIdOrderByCreatedAtAsc(d.getId()),
                "canApprove", accessGuard.isRepoAdmin(userId, repo));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> revisionFiles(Long draftId, int rev, Long userId) {
        DocDraft d = load(draftId);
        accessGuard.requireRepoMember(userId, d.getRepoId());
        List<Map<String, Object>> out = new ArrayList<>();
        latest(draftId, rev).values().forEach(f -> out.add(Json.map("path", f.getPath(), "action", f.getAction(), "content", f.getContent())));
        return out;
    }

    @Transactional(readOnly = true)
    public Optional<DocDraft> active(Long repoId) {
        return draftRepository.findFirstByRepoIdAndStatusIn(repoId, ACTIVE);
    }

    // ================================================================== edits

    @Transactional
    public DocDraft startManualDraft(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        return draftRepository.findFirstByRepoIdAndStatusIn(repoId, ACTIVE).orElseGet(() -> {
            DocDraft d = new DocDraft();
            d.setRepoId(repoId);
            d.setCreatedBy(userId);
            d.setSource(DraftSource.MANUAL_EDIT);
            d.setBaseDocCommitSha(repo.getDocCommitSha());
            return draftRepository.save(d);
        });
    }

    /** Saves a new revision. files: relative doc path -> full content (null = delete). */
    @Transactional
    public int saveRevision(Long draftId, Long userId, RevisionChangeType type, String instruction, Map<String, String> files) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, d.getRepoId());
        if (files == null || files.isEmpty()) {
            throw ApiException.badRequest("No file changes to save");
        }
        Map<String, String> normalized = new LinkedHashMap<>();
        files.forEach((p, c) -> normalized.put(normalizePath(repo, p), c));
        int rev = addRevision(d, userId, type, instruction, normalized);
        if (d.getStatus() == DraftStatus.IN_REVIEW) {
            d.setStatus(DraftStatus.OPEN);
        }
        AuditAction action = switch (type) {
            case AI_INSTRUCTION, GAP_ANSWER -> AuditAction.DOC_AI_INSTRUCTION;
            case REGENERATE -> AuditAction.DOC_REGENERATED;
            default -> AuditAction.DOC_DRAFT_EDITED;
        };
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, action, TargetType.DRAFT, d.getId(),
                Json.map("rev", rev, "paths", new ArrayList<>(normalized.keySet())));
        return rev;
    }

    /** Asks the AI to apply an instruction; returns before/after for the user to accept (nothing is saved). */
    public ProposalResult proposeInstruction(Long draftId, Long userId, String instruction, List<String> paths) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, d.getRepoId());
        ScmClient client = scmClientFactory.forUserOrRepo(userId, repo);
        Map<String, DocDraftFile> draftFiles = latest(d.getId(), d.getCurrentRev());
        Set<String> allPaths = new TreeSet<>(draftFiles.keySet());
        designDocRepository.findByRepoIdOrderByPathAsc(repo.getId()).forEach(doc -> allPaths.add(doc.getPath()));
        List<String> targets = new ArrayList<>();
        if (paths == null || paths.isEmpty()) {
            draftFiles.values().stream().filter(f -> f.getAction() != DraftFileAction.DELETE).limit(8).forEach(f -> targets.add(f.getPath()));
            if (!targets.contains(DocLayout.ARCHITECTURE) && allPaths.contains(DocLayout.ARCHITECTURE)) {
                targets.add(DocLayout.ARCHITECTURE);
            }
        } else {
            paths.forEach(p -> targets.add(normalizePath(repo, p)));
        }
        Map<String, String> current = currentContents(d, repo, client, targets);
        StringBuilder prompt = new StringBuilder("Instruction from the team:\n").append(instruction)
                .append("\n\nAll doc paths in this doc set:\n").append(String.join("\n", allPaths))
                .append("\n\nFiles you may change (relative paths):\n");
        current.forEach((p, c) -> prompt.append("\n=== ").append(p).append(" ===\n").append(c == null ? "(new file)" : c).append('\n'));
        FileUpdates updates = llmService.json(Prompts.DOC_EDITOR_SYSTEM, prompt.toString(), FileUpdates.class, new TokenUsage());
        List<Proposal> proposals = new ArrayList<>();
        if (updates.files() != null) {
            for (FileUpdate u : updates.files()) {
                if (u.path() == null || u.path().isBlank()) {
                    continue;
                }
                String path = normalizePath(repo, u.path());
                String before = current.containsKey(path) ? current.get(path) : currentContents(d, repo, client, List.of(path)).get(path);
                boolean delete = Boolean.TRUE.equals(u.delete());
                String after = delete ? null : LockedSections.restore(before, u.content());
                if (!delete && Objects.equals(before, after)) {
                    continue;
                }
                proposals.add(new Proposal(path, before, after, delete));
            }
        }
        return new ProposalResult(updates.summary(), proposals);
    }

    /** Regenerates one doc from the code it covers (optionally with guidance). Returns a proposal. */
    public ProposalResult proposeRegenerate(Long draftId, Long userId, String path, String guidance) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, d.getRepoId());
        ScmClient client = scmClientFactory.forUserOrRepo(userId, repo);
        String rel = normalizePath(repo, path);
        String current = currentContents(d, repo, client, List.of(rel)).get(rel);
        FrontMatter.Parsed parsed = FrontMatter.parse(current == null ? "" : current);
        Map<String, Object> meta = parsed.meta();
        DocType type = DocIndexer.parseType(meta.get("type"), rel);
        if (type == null) {
            throw ApiException.badRequest("Not a design doc path: " + rel);
        }
        List<String> covers = Json.strings(meta.get("covers"));
        String head = client.branchHead(repo.getFullName(), repo.getDefaultBranch());
        Map<String, String> sources = client.downloadSources(repo.getFullName(), head,
                p -> SourceExcerpts.isSource(p, repo.docPrefix()) && (covers.isEmpty() || Glob.matchesAny(covers, p)), 400, 600_000);
        String task = switch (type) {
            case OVERVIEW -> Prompts.ARCHITECTURE_TASK;
            case CODE_STRUCTURE -> Prompts.CODE_STRUCTURE_TASK;
            case DESIGN -> Prompts.DESIGN_TASK;
            case FUNCTIONAL_SPEC -> Prompts.SPEC_TASK;
        };
        String prompt = task + (guidance == null || guidance.isBlank() ? "" : "\n\nGuidance from the team: " + guidance)
                + "\n\nCurrent doc body:\n" + parsed.body() + "\n\nCode:\n" + SourceExcerpts.build(sources, null, 40_000);
        DocContent content = llmService.json(Prompts.DOC_WRITER_SYSTEM, prompt, DocContent.class, new TokenUsage());
        meta.put("type", type.name());
        meta.put("last_synced_sha", head);
        if (content.rules() != null && !content.rules().isEmpty()) {
            meta.put("rules", content.rules());
        }
        String after = LockedSections.restore(current, FrontMatter.write(meta, content.body()));
        return new ProposalResult("Regenerated " + rel + " from " + sources.size() + " source files", List.of(new Proposal(rel, current, after, false)));
    }

    @Transactional
    public DocGap answerGap(Long gapId, Long userId, String answer) {
        DocGap gap = gapRepository.findById(gapId).orElseThrow(() -> ApiException.notFound("Gap"));
        accessGuard.requireRepoMember(userId, gap.getRepoId());
        gap.setAnswer(answer);
        gap.setStatus(GapStatus.ANSWERED);
        gap.setAnsweredBy(userId);
        gap.setAnsweredAt(Instant.now());
        return gap;
    }

    @Transactional
    public void dismissGap(Long gapId, Long userId) {
        DocGap gap = gapRepository.findById(gapId).orElseThrow(() -> ApiException.notFound("Gap"));
        accessGuard.requireRepoMember(userId, gap.getRepoId());
        gap.setStatus(GapStatus.DISMISSED);
        gap.setAnsweredBy(userId);
        gap.setAnsweredAt(Instant.now());
    }

    @Transactional
    public int rollback(Long draftId, Long userId, int rev) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, d.getRepoId());
        if (rev < 1 || rev >= d.getCurrentRev()) {
            throw ApiException.badRequest("Pick an earlier revision");
        }
        Map<String, DocDraftFile> target = latest(draftId, rev);
        Map<String, DocDraftFile> current = latest(draftId, d.getCurrentRev());
        ScmClient client = null;
        Map<String, String> changes = new LinkedHashMap<>();
        for (String path : current.keySet()) {
            DocDraftFile t = target.get(path);
            DocDraftFile c = current.get(path);
            String targetContent;
            if (t == null) {
                if (client == null) {
                    client = scmClientFactory.forUserOrRepo(userId, repo);
                }
                targetContent = docReader.readOne(client, repo, path);
            } else {
                targetContent = t.getAction() == DraftFileAction.DELETE ? null : t.getContent();
            }
            String currentContent = c.getAction() == DraftFileAction.DELETE ? null : c.getContent();
            if (!Objects.equals(targetContent, currentContent)) {
                changes.put(path, targetContent);
            }
        }
        if (changes.isEmpty()) {
            return d.getCurrentRev();
        }
        int newRev = addRevision(d, userId, RevisionChangeType.ROLLBACK, "Rollback to revision " + rev, changes);
        if (d.getStatus() == DraftStatus.IN_REVIEW) {
            d.setStatus(DraftStatus.OPEN);
        }
        return newRev;
    }

    // ================================================================== review workflow

    @Transactional
    public DocDraft submit(Long draftId, Long userId) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, d.getRepoId());
        if (d.getCurrentRev() == 0) {
            throw ApiException.badRequest("The draft has no changes yet");
        }
        d.setStatus(DraftStatus.IN_REVIEW);
        d.setSubmittedAt(Instant.now());
        Set<Long> admins = new LinkedHashSet<>(accessGuard.workspaceAdmins(repo.getWorkspaceId()));
        admins.remove(userId);
        notificationService.notify(admins, NotificationType.DRAFT_SUBMITTED, "Design docs submitted for review: " + repo.getFullName(),
                "Revision " + d.getCurrentRev() + " is waiting for an admin to review and commit.", "#/draft/" + d.getId());
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, AuditAction.DOC_DRAFT_SUBMITTED, TargetType.DRAFT, d.getId(),
                Json.map("rev", d.getCurrentRev()));
        return d;
    }

    @Transactional
    public DocDraft requestChanges(Long draftId, Long userId, String note) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoAdmin(userId, d.getRepoId());
        if (d.getStatus() != DraftStatus.IN_REVIEW) {
            throw ApiException.badRequest("Only a draft in review can be sent back");
        }
        d.setStatus(DraftStatus.CHANGES_REQUESTED);
        markReviewed(d, userId, note);
        notificationService.notify(List.of(d.getCreatedBy()), NotificationType.CHANGES_REQUESTED, "Changes requested on design docs: " + repo.getFullName(),
                note, "#/draft/" + d.getId());
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, AuditAction.DOC_CHANGES_REQUESTED, TargetType.DRAFT, d.getId(), Json.map("note", note));
        return d;
    }

    @Transactional
    public DocDraft reject(Long draftId, Long userId, String note) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoAdmin(userId, d.getRepoId());
        d.setStatus(DraftStatus.REJECTED);
        markReviewed(d, userId, note);
        fileRepository.deleteByDraftId(d.getId());
        if (repo.getDocStatus() == DocStatus.AWAITING_DOC_REVIEW || repo.getDocStatus() == DocStatus.GENERATING_DOC) {
            repo.setDocStatus(docIndexer.hasBaseDocs(repo.getId()) ? DocIndexer.statusFor(repo) : DocStatus.NO_DOC);
        }
        notificationService.notify(List.of(d.getCreatedBy()), NotificationType.DRAFT_REJECTED, "Design docs draft rejected: " + repo.getFullName(),
                note, "#/repo/" + repo.getId());
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, AuditAction.DOC_REJECTED, TargetType.DRAFT, d.getId(), Json.map("note", note));
        return d;
    }

    /** Admin preview of validation errors/warnings before approving. */
    public DocValidator.ValidationResult validate(Long draftId, Long userId) {
        DocDraft d = load(draftId);
        CodeRepo repo = accessGuard.requireRepoAdmin(userId, d.getRepoId());
        return docPublisher.validate(userId, repo, changes(d));
    }

    /** Admin approves: validate, commit/PR to the doc branch, re-index, clear draft content. */
    public Map<String, Object> approve(Long draftId, Long userId) {
        DocDraft d = requireActive(draftId);
        CodeRepo repo = accessGuard.requireRepoAdmin(userId, d.getRepoId());
        if (d.getCurrentRev() == 0) {
            throw ApiException.badRequest("The draft has no changes");
        }
        DocPublisher.PublishResult result = docPublisher.publish(repo, userId, d.getId(), changes(d));
        tx.executeWithoutResult(s -> {
            DocDraft dd = load(draftId);
            CodeRepo r = codeRepoRepository.findById(repo.getId()).orElseThrow();
            dd.setStatus(DraftStatus.COMMITTED);
            markReviewed(dd, userId, null);
            dd.setCommitRef(result.commitRef());
            fileRepository.deleteByDraftId(dd.getId());
            if (result.committed()) {
                r.setDocStatus(DocStatus.READY);
            }
            Long teamId = accessGuard.teamIdOfRepo(r);
            auditService.record(teamId, userId, AuditAction.DOC_APPROVED, TargetType.DRAFT, dd.getId(), Json.map("rev", dd.getCurrentRev()));
            auditService.record(teamId, userId, AuditAction.DOC_COMMITTED, TargetType.DRAFT, dd.getId(),
                    Json.map("ref", result.commitRef(), "branch", r.effectiveDocBranch()));
            notificationService.notify(List.of(dd.getCreatedBy()), NotificationType.DRAFT_COMMITTED,
                    "Design docs approved: " + r.getFullName(), result.commitRef(), "#/repo/" + r.getId());
        });
        if (result.committed()) {
            docIndexer.index(repo.getId(), result.fullSet(), result.docCommitSha(), userId);
        }
        return Json.map("commitRef", result.commitRef(), "committed", result.committed(), "warnings", result.validation().warnings());
    }

    @Transactional
    public DocDraftComment addComment(Long draftId, Long userId, String docPath, String anchor, String content) {
        DocDraft d = load(draftId);
        accessGuard.requireRepoMember(userId, d.getRepoId());
        if (content == null || content.isBlank()) {
            throw ApiException.badRequest("Comment is empty");
        }
        DocDraftComment c = new DocDraftComment();
        c.setDraftId(draftId);
        c.setRev(d.getCurrentRev());
        c.setDocPath(docPath == null ? "" : docPath);
        c.setAnchor(anchor);
        c.setAuthorId(userId);
        c.setContent(content);
        return commentRepository.save(c);
    }

    @Transactional
    public void resolveComment(Long commentId, Long userId) {
        DocDraftComment c = commentRepository.findById(commentId).orElseThrow(() -> ApiException.notFound("Comment"));
        DocDraft d = load(c.getDraftId());
        accessGuard.requireRepoMember(userId, d.getRepoId());
        c.setResolved(true);
    }

    // ================================================================== helpers

    /** Latest version of each path in the draft, up to (and including) a revision. */
    public Map<String, DocDraftFile> latest(Long draftId, int uptoRev) {
        Map<String, DocDraftFile> out = new TreeMap<>();
        for (DocDraftFile f : fileRepository.findByDraftIdAndRevLessThanEqualOrderByRevAsc(draftId, uptoRev)) {
            out.put(f.getPath(), f);
        }
        return out;
    }

    private Map<String, DocPublisher.DraftChange> changes(DocDraft d) {
        Map<String, DocPublisher.DraftChange> changes = new LinkedHashMap<>();
        latest(d.getId(), d.getCurrentRev()).values().forEach(f ->
                changes.put(f.getPath(), new DocPublisher.DraftChange(f.getPath(), f.getAction(), f.getContent())));
        return changes;
    }

    private int addRevision(DocDraft draft, Long userId, RevisionChangeType type, String instruction, Map<String, String> files) {
        int rev = draft.getCurrentRev() + 1;
        Set<String> known = new HashSet<>(latest(draft.getId(), draft.getCurrentRev()).keySet());
        designDocRepository.findByRepoIdOrderByPathAsc(draft.getRepoId()).forEach(doc -> known.add(doc.getPath()));
        for (Map.Entry<String, String> e : files.entrySet()) {
            DocDraftFile f = new DocDraftFile();
            f.setDraftId(draft.getId());
            f.setRev(rev);
            f.setPath(e.getKey());
            f.setContent(e.getValue());
            f.setAction(e.getValue() == null ? DraftFileAction.DELETE : known.contains(e.getKey()) ? DraftFileAction.UPDATE : DraftFileAction.CREATE);
            fileRepository.save(f);
        }
        DocDraftRevision r = new DocDraftRevision();
        r.setDraftId(draft.getId());
        r.setRev(rev);
        r.setChangeType(type);
        r.setInstruction(instruction);
        r.setChangedPaths(files.keySet().toArray(new String[0]));
        r.setCreatedBy(userId);
        revisionRepository.save(r);
        draft.setCurrentRev(rev);
        draftRepository.save(draft);
        return rev;
    }

    private Map<String, String> currentContents(DocDraft d, CodeRepo repo, ScmClient client, Collection<String> paths) {
        Map<String, DocDraftFile> draftFiles = latest(d.getId(), d.getCurrentRev());
        Map<String, String> out = new LinkedHashMap<>();
        for (String p : paths) {
            DocDraftFile f = draftFiles.get(p);
            if (f != null) {
                out.put(p, f.getAction() == DraftFileAction.DELETE ? null : f.getContent());
            } else {
                out.put(p, docReader.readOne(client, repo, p));
            }
        }
        return out;
    }

    private void markReviewed(DocDraft d, Long userId, String note) {
        d.setReviewedBy(userId);
        d.setReviewedAt(Instant.now());
        d.setReviewNote(note);
    }

    private DocDraft load(Long draftId) {
        return draftRepository.findById(draftId).orElseThrow(() -> ApiException.notFound("Draft"));
    }

    private DocDraft requireActive(Long draftId) {
        DocDraft d = load(draftId);
        if (!ACTIVE.contains(d.getStatus())) {
            throw ApiException.badRequest("This draft is " + d.getStatus() + " and can no longer change");
        }
        return d;
    }

    static String normalizePath(CodeRepo repo, String path) {
        String p = path.trim();
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        if (p.startsWith(repo.docPrefix())) {
            p = p.substring(repo.docPrefix().length());
        }
        if (p.contains("..")) {
            throw ApiException.badRequest("Invalid doc path: " + path);
        }
        return p;
    }
}
