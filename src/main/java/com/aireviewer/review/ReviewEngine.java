package com.aireviewer.review;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.enums.*;
import com.aireviewer.common.jobs.JobContext;
import com.aireviewer.common.notify.NotificationService;
import com.aireviewer.common.util.Glob;
import com.aireviewer.common.util.Json;
import com.aireviewer.doc.DocLayout;
import com.aireviewer.doc.DocReader;
import com.aireviewer.doc.FrontMatter;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.DesignDoc;
import com.aireviewer.domain.Finding;
import com.aireviewer.domain.Review;
import com.aireviewer.domain.repository.CodeRepoRepository;
import com.aireviewer.domain.repository.DesignDocRepository;
import com.aireviewer.domain.repository.FindingRepository;
import com.aireviewer.domain.repository.ReviewRepository;
import com.aireviewer.llm.LlmModels.*;
import com.aireviewer.llm.LlmService;
import com.aireviewer.llm.Prompts;
import com.aireviewer.llm.TokenUsage;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import com.aireviewer.scm.ScmModels.ScmFile;
import com.aireviewer.scm.ScmModels.ScmPull;
import com.aireviewer.security.AccessGuard;
import com.aireviewer.sync.ArchChangeDetector;
import com.aireviewer.sync.SyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs one PR review. Reads only: the diff, the changed files, the doc sections that cover them,
 * a few context requests, and the provides/consumes of sibling repos. Never the whole code base.
 */
@Service
@RequiredArgsConstructor
public class ReviewEngine {

    private static final Logger LOGGER = Logger.getLogger(ReviewEngine.class.getName());
    private static final List<String> DEFAULT_IGNORE = List.of("**/package-lock.json", "**/yarn.lock", "**/*.min.js", "**/*.lock",
            "**/*.png", "**/*.jpg", "**/*.svg", "**/*.gif", "**/generated/**", "**/dist/**", "**/build/**", "**/target/**");
    private static final int DOC_CHARS = 15_000;
    private static final int CONTEXT_CHARS = 12_000;

    private final ReviewRepository reviewRepository;
    private final FindingRepository findingRepository;
    private final CodeRepoRepository codeRepoRepository;
    private final DesignDocRepository designDocRepository;
    private final ScmClientFactory scmClientFactory;
    private final DocReader docReader;
    private final ArchChangeDetector archChangeDetector;
    private final CrossRepoChecker crossRepoChecker;
    private final SyncService syncService;
    private final LlmService llmService;
    private final AccessGuard accessGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;

    @Value("${app.review.confidence-threshold:0.6}")
    private double threshold;
    @Value("${app.review.max-files:30}")
    private int maxFiles;
    @Value("${app.review.max-file-chars:40000}")
    private int maxFileChars;
    @Value("${app.review.batch-chars:60000}")
    private int batchChars;
    @Value("${app.review.max-context-requests:5}")
    private int maxContextRequests;

    public void run(Long reviewId, boolean syncFirst, JobContext ctx) {
        Instant started = Instant.now();
        Review review = reviewRepository.findById(reviewId).orElseThrow();
        review.setStatus(ReviewStatus.RUNNING);
        reviewRepository.save(review);
        try {
            execute(review, syncFirst, ctx);
            review.setStatus(ReviewStatus.DONE);
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Review {0} failed: {1}", new String[]{String.valueOf(reviewId), e.getMessage()});
            review.setStatus(ReviewStatus.FAILED);
            review.setError(Json.truncate(e.getMessage(), 2000));
            throw e;
        } finally {
            review.setFinishedAt(Instant.now());
            review.setDurationMs((int) Duration.between(started, Instant.now()).toMillis());
            reviewRepository.save(review);
            if (review.getStatus() == ReviewStatus.DONE) {
                notificationService.notify(List.of(review.getRequestedBy()), NotificationType.REVIEW_DONE,
                        "Review finished: PR #" + review.getPrNumber(), review.getPrTitle(), "#/review/" + review.getId());
            }
        }
    }

    private void execute(Review review, boolean syncFirst, JobContext ctx) {
        CodeRepo repo = codeRepoRepository.findById(review.getRepoId()).orElseThrow();
        ScmClient client = scmClientFactory.forUserOrRepo(review.getRequestedBy(), repo);
        TokenUsage usage = new TokenUsage();
        boolean full = review.getMode() == ReviewMode.FULL;

        ctx.progress(5, "Loading pull request");
        ScmPull pull = client.getPull(repo.getFullName(), review.getPrNumber());
        review.setPrTitle(pull.title());
        review.setBaseSha(pull.baseSha());
        review.setHeadSha(pull.headSha());

        Map<String, String> draftDocs = Map.of();
        if (full && syncFirst) {
            ctx.progress(8, "Syncing docs before review");
            SyncService.RepoSyncOutcome outcome = syncService.syncRepo(repo, review.getRequestedBy());
            draftDocs = outcome.draftedFiles();
            repo = codeRepoRepository.findById(repo.getId()).orElse(repo);
            review.setDocSynced(true);
        } else if (full) {
            review.setDocSynced(repo.getDocSyncedSha() != null && repo.getDocSyncedSha().equals(repo.getHeadSha()));
        }

        // ---- docs: overview first (gives ignore globs + rules)
        Map<String, String> docs = new LinkedHashMap<>();
        List<DesignDoc> index = full ? designDocRepository.findByRepoIdOrderByPathAsc(repo.getId()) : List.of();
        List<String> ignore = new ArrayList<>(DEFAULT_IGNORE);
        ignore.add(repo.docPrefix() + "**");
        if (full) {
            String overview = draftDocs.getOrDefault(DocLayout.ARCHITECTURE, docReader.readOne(client, repo, DocLayout.ARCHITECTURE));
            if (overview != null) {
                docs.put(DocLayout.ARCHITECTURE, overview);
                ignore.addAll(Json.strings(FrontMatter.parse(overview).meta().get("ignore")));
            }
        }

        ctx.progress(12, "Reading the diff");
        List<ScmFile> allFiles = client.pullFiles(repo.getFullName(), review.getPrNumber());
        List<ScmFile> files = allFiles.stream()
                .filter(f -> !f.removed() && !Glob.matchesAny(ignore, f.path()))
                .sorted((a, b) -> Integer.compare(RiskScorer.fileScore(b), RiskScorer.fileScore(a)))
                .limit(maxFiles)
                .toList();
        review.setRiskLevel(RiskScorer.level(allFiles));

        Map<String, String> contents = new LinkedHashMap<>();
        Map<String, DiffLines.Lines> diffLines = new HashMap<>();
        for (ScmFile f : files) {
            String c = client.fileContent(repo.getFullName(), f.path(), pull.headSha());
            if (c != null) {
                contents.put(f.path(), Json.truncate(SecretRedactor.redact(c), maxFileChars));
                diffLines.put(f.path(), DiffLines.parse(f.patch()));
            }
        }

        // ---- docs that cover the changed files
        List<Map<String, Object>> docsUsed = new ArrayList<>();
        if (full) {
            Set<String> wanted = new LinkedHashSet<>();
            wanted.add(DocLayout.CODE_STRUCTURE);
            for (DesignDoc d : index) {
                List<String> covers = d.getCovers() == null ? List.of() : Arrays.asList(d.getCovers());
                if (Glob.isSpecific(covers) && contents.keySet().stream().anyMatch(p -> Glob.matchesAny(covers, p))) {
                    wanted.add(d.getPath());
                }
            }
            for (String p : wanted) {
                String c = draftDocs.containsKey(p) ? draftDocs.get(p) : docReader.readOne(client, repo, p);
                if (c != null) {
                    docs.put(p, c);
                }
            }
            Map<String, String> drafted = draftDocs;
            docs.forEach((p, c) -> docsUsed.add(Json.map("path", p, "fromDraft", drafted.containsKey(p))));
        }
        review.setDocsUsed(docsUsed);
        review.setDocSha(repo.getDocCommitSha());
        review.setDocBranch(repo.effectiveDocBranch());

        // ---- cross repo contracts
        List<Map<String, Object>> crossWarnings = List.of();
        if (full) {
            ctx.progress(20, "Checking cross-repo contracts");
            ArchChangeDetector.ArchChanges changes = archChangeDetector.detect(client, repo, pull.baseSha(), pull.headSha(), allFiles, index);
            crossWarnings = crossRepoChecker.check(repo, changes.removedEndpoints(), changes.addedConsumes());
        }
        review.setCrossRepoWarnings(crossWarnings);

        String rules = rules(docs);
        String language = repo.getLanguage();

        // ---- context requests (provider-agnostic "tool use")
        Map<String, String> extraContext = new LinkedHashMap<>();
        if (full && maxContextRequests > 0) {
            ctx.progress(25, "Collecting extra context");
            String prompt = String.format(Prompts.CONTEXT_REQUEST_TASK, maxContextRequests)
                    + "\n\nPR: " + pull.title() + "\n\nDOCS\n" + docsBlock(docs, 6000) + "\n\nDIFF\n" + diffBlock(files, 20_000);
            ContextRequests requests = llmService.json(Prompts.REVIEW_SYSTEM, prompt, ContextRequests.class, usage);
            if (requests.requests() != null) {
                CodeRepo current = repo;
                requests.requests().stream().limit(maxContextRequests).forEach(r -> fulfil(client, current, pull.headSha(), r, extraContext, contents));
            }
        }

        // ---- pass 1: per file batches
        List<RawFinding> raw = new ArrayList<>();
        List<List<ScmFile>> batches = batches(files, contents);
        int b = 0;
        for (List<ScmFile> batch : batches) {
            ctx.progress(30 + 40 * b++ / Math.max(1, batches.size()), "Reviewing files (" + b + "/" + batches.size() + ")");
            StringBuilder p = new StringBuilder(Prompts.REVIEW_FILES_TASK).append('\n').append(Prompts.languageChecklist(language));
            if (!rules.isEmpty()) {
                p.append("\n\nTEAM RULES FROM THE DESIGN DOCS\n").append(rules);
            }
            for (ScmFile f : batch) {
                p.append("\n\n=== ").append(f.path()).append(" ===\nDIFF:\n").append(Json.truncate(f.patch(), 8000))
                        .append("\nNEW FILE (numbered):\n").append(numbered(contents.get(f.path())));
            }
            addAll(raw, llmService.json(Prompts.REVIEW_SYSTEM, p.toString(), FindingList.class, usage));
        }

        // ---- pass 2: architecture / spec against the docs
        if (full && !docs.isEmpty()) {
            ctx.progress(72, "Checking against the design docs");
            StringBuilder p = new StringBuilder(Prompts.REVIEW_ARCH_TASK)
                    .append("\n\nDESIGN DOCS\n").append(docsBlock(docs, DOC_CHARS))
                    .append("\n\nDIFF\n").append(diffBlock(files, 30_000));
            if (!crossWarnings.isEmpty()) {
                p.append("\n\nCROSS-REPO CONTRACT WARNINGS\n");
                crossWarnings.forEach(w -> p.append("- ").append(w.get("message")).append('\n'));
            }
            if (!extraContext.isEmpty()) {
                p.append("\n\nEXTRA CONTEXT\n");
                extraContext.forEach((k, v) -> p.append("=== ").append(k).append(" ===\n").append(v).append('\n'));
            }
            addAll(raw, llmService.json(Prompts.REVIEW_SYSTEM, p.toString(), FindingList.class, usage));
        }

        // ---- validate (evidence + location) then AI verify
        ctx.progress(82, "Verifying findings");
        List<Finding> candidates = new ArrayList<>();
        List<RawFinding> kept = new ArrayList<>();
        for (RawFinding r : raw) {
            Finding f = FindingValidator.validate(r, contents, docs, diffLines, Math.min(threshold, 0.4));
            if (f != null) {
                candidates.add(f);
                kept.add(r);
            }
        }
        List<Finding> verified = verify(candidates, contents, usage);
        List<Finding> finals = FindingValidator.dedupe(verified.stream().filter(f -> f.getConfidence() >= threshold).toList());

        ctx.progress(95, "Saving findings");
        for (Finding f : finals) {
            f.setReviewId(review.getId());
            findingRepository.save(f);
        }
        review.setSummary(summary(review, files.size(), allFiles.size(), finals, crossWarnings, full, docs.isEmpty()));
        review.setModel(llmService.modelName());
        review.setTokensUsed(usage.getTotal());
        auditService.record(accessGuard.teamIdOfRepo(repo), review.getRequestedBy(), AuditAction.REVIEW_RUN, TargetType.REVIEW, review.getId(),
                Json.map("pr", review.getPrNumber(), "mode", review.getMode().name(), "findings", finals.size(), "tokens", usage.getTotal()));
        if (full && Boolean.FALSE.equals(review.getDocSynced())) {
            auditService.record(accessGuard.teamIdOfRepo(repo), review.getRequestedBy(), AuditAction.REVIEW_SKIPPED_SYNC, TargetType.REVIEW,
                    review.getId(), Json.map("docSyncedSha", repo.getDocSyncedSha(), "head", repo.getHeadSha()));
        }
        LOGGER.log(Level.INFO, "Review {0}: {1} raw, {2} validated, {3} final", new String[]{String.valueOf(review.getId()),
                String.valueOf(raw.size()), String.valueOf(kept.size()), String.valueOf(finals.size())});
    }

    private List<Finding> verify(List<Finding> candidates, Map<String, String> contents, TokenUsage usage) {
        if (candidates.isEmpty()) {
            return candidates;
        }
        StringBuilder p = new StringBuilder(Prompts.VERIFY_TASK).append("\n\nFINDINGS\n");
        Set<String> files = new LinkedHashSet<>();
        for (int i = 0; i < candidates.size(); i++) {
            Finding f = candidates.get(i);
            files.add(f.getFilePath());
            p.append(i).append(". [").append(f.getSeverity()).append('/').append(f.getCategory()).append("] ")
                    .append(f.getFilePath()).append(':').append(f.getStartLine()).append(" - ").append(f.getMessage()).append('\n');
        }
        p.append("\nCODE\n");
        int budget = batchChars;
        for (String path : files) {
            String c = numbered(contents.get(path));
            if (c.length() > budget) {
                break;
            }
            budget -= c.length();
            p.append("=== ").append(path).append(" ===\n").append(c).append('\n');
        }
        VerifyResult result = llmService.json(Prompts.REVIEW_SYSTEM, p.toString(), VerifyResult.class, usage);
        List<Finding> out = new ArrayList<>();
        if (result.keep() == null) {
            return out;
        }
        for (VerifyItem item : result.keep()) {
            if (item == null || item.index() == null || item.index() < 0 || item.index() >= candidates.size()) {
                continue;
            }
            Finding f = candidates.get(item.index());
            if (item.confidence() != null) {
                f.setConfidence(Math.min(f.getConfidence(), item.confidence()) * 0.5 + item.confidence() * 0.5);
            }
            out.add(f);
        }
        return out;
    }

    private void fulfil(ScmClient client, CodeRepo repo, String headSha, ContextRequest r, Map<String, String> extra, Map<String, String> contents) {
        if (r == null || r.tool() == null || r.arg() == null || r.arg().isBlank()) {
            return;
        }
        try {
            switch (r.tool()) {
                case "read_file" -> {
                    String path = r.arg().replaceFirst("^/+", "");
                    String c = client.fileContent(repo.getFullName(), path, headSha);
                    if (c != null) {
                        String safe = Json.truncate(SecretRedactor.redact(c), CONTEXT_CHARS);
                        extra.put("file " + path, safe);
                        contents.putIfAbsent(path, safe);
                    }
                }
                case "search_code" -> extra.put("search " + r.arg(), String.join("\n", client.searchCode(repo.getFullName(), r.arg())));
                case "read_doc" -> {
                    String c = docReader.readOne(client, repo, r.arg().replaceFirst("^/+", "").replace(repo.docPrefix(), ""));
                    if (c != null) {
                        extra.put("doc " + r.arg(), Json.truncate(c, CONTEXT_CHARS));
                    }
                }
                default -> LOGGER.log(Level.FINE, "Unknown context tool {0}", new String[]{r.tool()});
            }
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Context request {0} failed: {1}", new String[]{r.tool(), e.getMessage()});
        }
    }

    private List<List<ScmFile>> batches(List<ScmFile> files, Map<String, String> contents) {
        List<List<ScmFile>> out = new ArrayList<>();
        List<ScmFile> current = new ArrayList<>();
        int size = 0;
        for (ScmFile f : files) {
            String c = contents.get(f.path());
            if (c == null) {
                continue;
            }
            int len = c.length() + (f.patch() == null ? 0 : Math.min(8000, f.patch().length()));
            if (!current.isEmpty() && size + len > batchChars) {
                out.add(current);
                current = new ArrayList<>();
                size = 0;
            }
            current.add(f);
            size += len;
        }
        if (!current.isEmpty()) {
            out.add(current);
        }
        return out;
    }

    private static void addAll(List<RawFinding> out, FindingList list) {
        if (list != null && list.findings() != null) {
            list.findings().stream().filter(Objects::nonNull).forEach(out::add);
        }
    }

    private static String rules(Map<String, String> docs) {
        StringBuilder sb = new StringBuilder();
        docs.forEach((p, c) -> Json.strings(FrontMatter.parse(c).meta().get("rules")).forEach(r -> sb.append("- ").append(r).append(" (").append(p).append(")\n")));
        return sb.toString();
    }

    private static String docsBlock(Map<String, String> docs, int perDoc) {
        StringBuilder sb = new StringBuilder();
        docs.forEach((p, c) -> sb.append("=== ").append(p).append(" ===\n").append(Json.truncate(c, perDoc)).append("\n\n"));
        return sb.toString();
    }

    private static String diffBlock(List<ScmFile> files, int budget) {
        StringBuilder sb = new StringBuilder();
        for (ScmFile f : files) {
            if (f.patch() == null) {
                continue;
            }
            String chunk = "--- " + f.path() + "\n" + Json.truncate(f.patch(), 6000) + "\n";
            if (sb.length() + chunk.length() > budget) {
                sb.append("... (more files omitted)\n");
                break;
            }
            sb.append(chunk);
        }
        return sb.toString();
    }

    private static String numbered(String content) {
        if (content == null) {
            return "";
        }
        String[] lines = content.split("\n", -1);
        StringBuilder sb = new StringBuilder(content.length() + lines.length * 6);
        for (int i = 0; i < lines.length; i++) {
            sb.append(i + 1).append(": ").append(lines[i]).append('\n');
        }
        return sb.toString();
    }

    private static String summary(Review review, int reviewed, int total, List<Finding> findings, List<Map<String, Object>> cross,
                                  boolean full, boolean noDocs) {
        StringBuilder sb = new StringBuilder("## AI review: PR #").append(review.getPrNumber()).append("\n\n");
        sb.append("Mode: **").append(full ? "Full (design-aware)" : "Quick (language-level)").append("**, risk **")
                .append(review.getRiskLevel()).append("**, reviewed ").append(reviewed).append(" of ").append(total).append(" changed files.\n\n");
        if (findings.isEmpty()) {
            sb.append("No issues found with enough evidence.\n");
        } else {
            Map<Severity, Long> bySeverity = new EnumMap<>(Severity.class);
            findings.forEach(f -> bySeverity.merge(f.getSeverity(), 1L, Long::sum));
            sb.append("Findings: ");
            List<String> parts = new ArrayList<>();
            List<Severity> order = new ArrayList<>(List.of(Severity.values()));
            Collections.reverse(order);
            order.forEach(s -> {
                if (bySeverity.containsKey(s)) {
                    parts.add(bySeverity.get(s) + " " + s.name().toLowerCase(Locale.ROOT));
                }
            });
            sb.append(String.join(", ", parts)).append(".\n");
            long outside = findings.stream().filter(f -> !f.isInDiff()).count();
            if (outside > 0) {
                sb.append("\n").append(outside).append(" finding(s) point at lines outside the diff and are listed here only.\n");
            }
        }
        if (!cross.isEmpty()) {
            sb.append("\n### Cross-repo contracts\n");
            cross.forEach(w -> sb.append("- ").append(w.get("message")).append('\n'));
        }
        if (full && Boolean.FALSE.equals(review.getDocSynced())) {
            sb.append("\n> Design docs are older than the latest commit; architecture checks may be incomplete.\n");
        }
        if (!full || noDocs) {
            sb.append("\n> This was a language-level review. Set up design docs for this repo to get architecture, spec and cross-repo checks.\n");
        }
        return sb.toString();
    }
}
