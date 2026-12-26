package com.aireviewer.doc;

import com.aireviewer.common.enums.*;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.jobs.JobService;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.*;
import com.aireviewer.domain.repository.*;
import com.aireviewer.llm.LlmService;
import com.aireviewer.llm.Prompts;
import com.aireviewer.llm.TokenUsage;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import com.aireviewer.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Repo-level doc operations: refresh index, start generation, read a doc, doc chat, gaps, self-sync kit. */
@Service
@RequiredArgsConstructor
public class DocService {

    private final AccessGuard accessGuard;
    private final ScmClientFactory scmClientFactory;
    private final DocReader docReader;
    private final DocIndexer docIndexer;
    private final DocGenerator docGenerator;
    private final DraftService draftService;
    private final JobService jobService;
    private final LlmService llmService;
    private final CodeRepoRepository codeRepoRepository;
    private final DesignDocRepository designDocRepository;
    private final DocGapRepository gapRepository;
    private final DocChatMessageRepository chatRepository;

    /** Re-reads the committed docs from the repo and rebuilds the index cards. */
    public List<DesignDoc> refresh(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        ScmClient client = scmClientFactory.forUserOrRepo(userId, repo);
        refreshWith(client, repo);
        return designDocRepository.findByRepoIdOrderByPathAsc(repoId);
    }

    /** Used by sync and add-repo: update head sha + index from the doc branch. */
    public void refreshWith(ScmClient client, CodeRepo repo) {
        String head = client.branchHead(repo.getFullName(), repo.getDefaultBranch());
        codeRepoRepository.findById(repo.getId()).ifPresent(r -> {
            r.setHeadSha(head);
            codeRepoRepository.save(r);
        });
        DocReader.DocSet set = docReader.readCommitted(client, repo);
        docIndexer.index(repo.getId(), set.files(), set.branchHeadSha(), null);
    }

    @Transactional
    public Job generate(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        if (draftService.active(repoId).isPresent()) {
            throw ApiException.conflict("A docs draft is already open for this repo; finish or reject it first");
        }
        DocStatus previous = repo.getDocStatus();
        repo.setDocStatus(DocStatus.GENERATING_DOC);
        return jobService.submit(JobType.DOC_GENERATE, TargetType.REPO, repoId, userId,
                ctx -> docGenerator.generate(repoId, userId, previous, ctx));
    }

    @Transactional(readOnly = true)
    public List<DesignDoc> list(Long repoId, Long userId) {
        accessGuard.requireRepoMember(userId, repoId);
        return designDocRepository.findByRepoIdOrderByPathAsc(repoId);
    }

    public Map<String, Object> content(Long repoId, Long userId, String path) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        String rel = DraftService.normalizePath(repo, path);
        String content = docReader.readOne(scmClientFactory.forUserOrRepo(userId, repo), repo, rel);
        if (content == null) {
            throw ApiException.notFound("Doc " + rel);
        }
        return Json.map("path", rel, "content", content);
    }

    @Transactional(readOnly = true)
    public List<DocGap> gaps(Long repoId, Long userId) {
        accessGuard.requireRepoMember(userId, repoId);
        return gapRepository.findByRepoIdOrderByCreatedAtDesc(repoId);
    }

    @Transactional(readOnly = true)
    public List<DocChatMessage> chatHistory(Long repoId, Long userId) {
        accessGuard.requireRepoMember(userId, repoId);
        List<DocChatMessage> list = new ArrayList<>(chatRepository.findTop20ByRepoIdAndUserIdOrderByCreatedAtDesc(repoId, userId));
        Collections.reverse(list);
        return list;
    }

    /** "Ask doubts" about the docs. Loads the overview + docs whose name appears in the question. */
    public DocChatMessage chat(Long repoId, Long userId, String question) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        if (question == null || question.isBlank()) {
            throw ApiException.badRequest("Ask something");
        }
        ScmClient client = scmClientFactory.forUserOrRepo(userId, repo);
        List<String> wanted = new ArrayList<>();
        String q = question.toLowerCase(Locale.ROOT);
        for (DesignDoc d : designDocRepository.findByRepoIdOrderByPathAsc(repoId)) {
            String stem = d.getPath().replaceAll(".*/", "").replace(".md", "").toLowerCase(Locale.ROOT);
            if (d.getDocType() == DocType.OVERVIEW || q.contains(stem) || q.contains(d.getTitle().toLowerCase(Locale.ROOT))) {
                wanted.add(d.getPath());
            }
        }
        Map<String, String> docs = docReader.readMany(client, repo, wanted.stream().limit(4).toList());
        StringBuilder prompt = new StringBuilder();
        docs.forEach((p, c) -> prompt.append("=== ").append(p).append(" ===\n").append(Json.truncate(c, 20_000)).append("\n\n"));
        prompt.append("Conversation so far:\n");
        for (DocChatMessage m : chatHistory(repoId, userId)) {
            prompt.append(m.getRole()).append(": ").append(Json.truncate(m.getContent(), 2000)).append('\n');
        }
        prompt.append("USER: ").append(question);
        String answer = llmService.text(Prompts.DOC_CHAT_SYSTEM, prompt.toString(), new TokenUsage());
        save(repoId, userId, ChatRole.USER, question);
        return save(repoId, userId, ChatRole.ASSISTANT, answer);
    }

    private DocChatMessage save(Long repoId, Long userId, ChatRole role, String content) {
        DocChatMessage m = new DocChatMessage();
        m.setRepoId(repoId);
        m.setUserId(userId);
        m.setRole(role);
        m.setContent(content);
        return chatRepository.save(m);
    }

    /** Files a team drops into its own AI tool to keep the docs in sync itself. */
    public List<Map<String, Object>> selfSyncKit(Long repoId, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        String folder = repo.docPrefix();
        String branch = repo.effectiveDocBranch();
        boolean dedicated = repo.getDocBranch() != null && !repo.getDocBranch().isBlank() && !repo.getDocBranch().equals(repo.getDefaultBranch());
        String where = dedicated
                ? "The docs live on branch `" + branch + "` in `" + folder + "`. Use a worktree so you do not leave the code branch:\n"
                + "   git worktree add ../design-docs " + branch + "   (edit files in ../design-docs/" + folder + ", commit, push, then git worktree remove ../design-docs)\n"
                : "The docs live in `" + folder + "` on the current branch.\n";
        String prompt = "# Sync design docs\n\n" + where + "\n"
                + "1. Read `last_synced_sha` from the front matter of `" + folder + DocLayout.ARCHITECTURE + "`.\n"
                + "2. Run `git diff <last_synced_sha>..HEAD --stat` on the code branch and look only at changed files.\n"
                + "3. Update a doc ONLY if the architecture or behaviour changed: endpoints (provides), calls to other services (consumes),\n"
                + "   modules/packages, layers, events, business rules. Map changed files to docs through each doc's `covers` globs.\n"
                + "4. Keep the YAML front matter valid (see `" + folder + DocLayout.SCHEMA_FILE + "`). Update `provides` / `consumes` lists.\n"
                + "5. Never change text between `<!-- ai-review:locked -->` and `<!-- /ai-review:locked -->`.\n"
                + "6. Set `last_synced_sha` to the current code HEAD in every doc you touched and in ARCHITECTURE.md.\n"
                + "7. Show me the diff before saving.\n";
        String schema = FrontMatter.toYaml(Json.map("ai-review", Json.map(
                "version", "1 (required)",
                "type", "OVERVIEW | CODE_STRUCTURE | DESIGN | FUNCTIONAL_SPEC (required)",
                "title", "string (required)",
                "covers", "[path globs this doc describes, e.g. src/main/java/com/shop/payment/**]",
                "related", "[other doc paths, e.g. specs/payment.md]",
                "provides", "[\"METHOD /path\" APIs this code exposes]",
                "consumes", "[{service: name, api: \"METHOD /path\"}]",
                "rules", "[rules a reviewer must enforce]",
                "ignore", "[globs reviews should skip] (OVERVIEW only)",
                "last_synced_sha", "code commit the doc matches")));
        List<Map<String, Object>> files = new ArrayList<>();
        files.add(Json.map("path", "design-doc-sync.md", "description", "Paste into any AI chat", "content", prompt));
        files.add(Json.map("path", ".claude/commands/sync-design-doc.md", "description", "Claude Code slash command: /sync-design-doc", "content", prompt));
        files.add(Json.map("path", "CLAUDE.md (snippet)", "description", "Append to CLAUDE.md",
                "content", "## Design docs\nWhen a change alters endpoints, module boundaries, service-to-service calls or business rules, "
                        + "update the design docs in `" + folder + "`" + (dedicated ? " on branch `" + branch + "`" : "")
                        + " following `/sync-design-doc`. Keep the `ai-review` front matter valid and bump `last_synced_sha`.\n"));
        files.add(Json.map("path", ".cursorrules (snippet)", "description", "Append to .cursorrules",
                "content", "Keep design docs in " + folder + " in sync with architecture changes (provides/consumes/modules/rules); "
                        + "never edit ai-review:locked blocks; bump last_synced_sha.\n"));
        files.add(Json.map("path", folder + DocLayout.SCHEMA_FILE, "description", "Front matter schema", "content", schema));
        return files;
    }
}
