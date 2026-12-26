package com.aireviewer.doc;

import com.aireviewer.common.enums.DocStatus;
import com.aireviewer.common.enums.DraftSource;
import com.aireviewer.common.enums.GapType;
import com.aireviewer.common.enums.RevisionChangeType;
import com.aireviewer.common.jobs.JobContext;
import com.aireviewer.common.util.Json;
import com.aireviewer.doc.scan.RepoScanner;
import com.aireviewer.doc.scan.RepoScanner.JavaClassInfo;
import com.aireviewer.doc.scan.RepoScanner.RepoScan;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.repository.CodeRepoRepository;
import com.aireviewer.llm.LlmModels.DocContent;
import com.aireviewer.llm.LlmModels.GapItem;
import com.aireviewer.llm.LlmService;
import com.aireviewer.llm.Prompts;
import com.aireviewer.llm.TokenUsage;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * First-time doc set generation: CODE_STRUCTURE -> ARCHITECTURE -> designs/ -> specs/.
 * Front matter is built from parser facts; the AI writes only the prose, rules and gaps.
 * Source code is held in memory for the duration of the job only.
 */
@Service
@RequiredArgsConstructor
public class DocGenerator {

    private final ScmClientFactory scmClientFactory;
    private final RepoScanner repoScanner;
    private final LlmService llmService;
    private final DraftService draftService;
    private final CodeRepoRepository codeRepoRepository;

    @Value("${app.docs.max-modules:8}")
    private int maxModules;
    @Value("${app.docs.max-source-files:2000}")
    private int maxSourceFiles;
    @Value("${app.docs.max-source-chars:4000000}")
    private long maxSourceChars;
    @Value("${app.docs.module-excerpt-chars:30000}")
    private int excerptChars;

    public void generate(Long repoId, Long userId, DocStatus previousStatus, JobContext ctx) {
        try {
            doGenerate(repoId, userId, ctx);
        } catch (RuntimeException e) {
            codeRepoRepository.findById(repoId).ifPresent(r -> {
                if (r.getDocStatus() == DocStatus.GENERATING_DOC) {
                    r.setDocStatus(previousStatus);
                    codeRepoRepository.save(r);
                }
            });
            throw e;
        }
    }

    private void doGenerate(Long repoId, Long userId, JobContext ctx) {
        CodeRepo repo = codeRepoRepository.findById(repoId).orElseThrow();
        ScmClient client = scmClientFactory.forRepo(repo);
        String head = client.branchHead(repo.getFullName(), repo.getDefaultBranch());
        if (head == null) {
            throw new IllegalStateException("Default branch " + repo.getDefaultBranch() + " not found");
        }
        ctx.progress(5, "Downloading sources");
        Map<String, String> sources = client.downloadSources(repo.getFullName(), head,
                p -> SourceExcerpts.isSource(p, repo.docPrefix()), maxSourceFiles, maxSourceChars);
        ctx.progress(15, "Scanning code structure (" + sources.size() + " files)");
        RepoScan scan = repoScanner.scan(sources, maxModules);
        TokenUsage usage = new TokenUsage();
        String facts = facts(scan);
        List<String> modules = new ArrayList<>(scan.moduleGlobs().keySet());
        List<String> docIndex = new ArrayList<>(List.of(DocLayout.CODE_STRUCTURE));
        modules.forEach(m -> {
            docIndex.add(DocLayout.designPath(m));
            docIndex.add(DocLayout.specPath(m));
        });

        Map<String, String> files = new LinkedHashMap<>();
        List<DraftService.GapSeed> gaps = new ArrayList<>();

        ctx.progress(20, "Writing CODE_STRUCTURE.md");
        DocContent structure = llmService.json(Prompts.DOC_WRITER_SYSTEM, Prompts.CODE_STRUCTURE_TASK + "\n\nFACTS\n" + facts,
                DocContent.class, usage);
        files.put(DocLayout.CODE_STRUCTURE, FrontMatter.write(structureMeta(scan, head, structure.rules()), structure.body()));
        collectGaps(gaps, DocLayout.CODE_STRUCTURE, structure.gaps());

        ctx.progress(30, "Writing ARCHITECTURE.md");
        DocContent architecture = llmService.json(Prompts.DOC_WRITER_SYSTEM, Prompts.ARCHITECTURE_TASK
                + "\n\nDocs in this set (link them in the index): " + String.join(", ", docIndex)
                + "\n\nFACTS\n" + facts, DocContent.class, usage);
        files.put(DocLayout.ARCHITECTURE, FrontMatter.write(overviewMeta(scan, head, architecture.rules(), docIndex), architecture.body()));
        collectGaps(gaps, DocLayout.ARCHITECTURE, architecture.gaps());

        int i = 0;
        for (String module : modules) {
            int pct = 35 + (int) (60.0 * i++ / Math.max(1, modules.size()));
            List<JavaClassInfo> classes = scan.classesIn(module);
            List<String> globs = scan.moduleGlobs().get(module);
            Map<String, String> moduleSources = sources.entrySet().stream()
                    .filter(e -> com.aireviewer.common.util.Glob.matchesAny(globs, e.getKey()))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
            String moduleFacts = moduleFacts(module, globs, classes, scan);
            String excerpt = SourceExcerpts.build(moduleSources, classes, excerptChars);

            ctx.progress(pct, "Writing design for " + module);
            String designPath = DocLayout.designPath(module);
            String specPath = DocLayout.specPath(module);
            DocContent design = llmService.json(Prompts.DOC_WRITER_SYSTEM, Prompts.DESIGN_TASK
                    + "\n\nMODULE FACTS\n" + moduleFacts + "\n\nCODE\n" + excerpt, DocContent.class, usage);
            files.put(designPath, FrontMatter.write(featureMeta("DESIGN", module + " design", globs, specPath, head,
                    scan.provided(classes), scan.consumed(classes), design.rules()), design.body()));
            collectGaps(gaps, designPath, design.gaps());

            ctx.progress(pct + 3, "Writing functional spec for " + module);
            DocContent spec = llmService.json(Prompts.DOC_WRITER_SYSTEM, Prompts.SPEC_TASK
                    + "\n\nMODULE FACTS\n" + moduleFacts + "\n\nCODE\n" + excerpt, DocContent.class, usage);
            files.put(specPath, FrontMatter.write(featureMeta("FUNCTIONAL_SPEC", module + " functional spec", globs, designPath, head,
                    List.of(), List.of(), spec.rules()), spec.body()));
            collectGaps(gaps, specPath, spec.gaps());
        }

        ctx.progress(97, "Saving draft");
        draftService.saveGenerated(repoId, userId, DraftSource.GENERATE, RevisionChangeType.AI_GENERATED,
                "Generated from " + head + " (" + usage.getTotal() + " tokens)", files, gaps, false);
    }

    // ------------------------------------------------------------------ front matter

    private static Map<String, Object> structureMeta(RepoScan scan, String head, List<String> rules) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 1);
        m.put("type", "CODE_STRUCTURE");
        m.put("title", "Code structure");
        m.put("covers", List.of("**"));
        m.put("layers", new ArrayList<>(scan.layers()));
        m.put("modules", scan.moduleGlobs());
        m.put("rules", rules == null ? List.of() : rules);
        m.put("last_synced_sha", head);
        return m;
    }

    private static Map<String, Object> overviewMeta(RepoScan scan, String head, List<String> rules, List<String> related) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 1);
        m.put("type", "OVERVIEW");
        m.put("title", "Architecture");
        m.put("covers", List.of("**"));
        m.put("related", related);
        m.put("layers", new ArrayList<>(scan.layers()));
        m.put("modules", scan.moduleGlobs());
        m.put("provides", scan.provided(scan.classes()));
        m.put("consumes", consumesList(scan.consumed(scan.classes())));
        m.put("rules", rules == null ? List.of() : rules);
        m.put("ignore", List.of());
        m.put("last_synced_sha", head);
        return m;
    }

    private static Map<String, Object> featureMeta(String type, String title, List<String> covers, String related, String head,
                                                   List<String> provides, List<RepoScanner.ConsumedApi> consumes, List<String> rules) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 1);
        m.put("type", type);
        m.put("title", title);
        m.put("covers", covers);
        m.put("related", List.of(related));
        if (!provides.isEmpty()) {
            m.put("provides", provides);
        }
        if (!consumes.isEmpty()) {
            m.put("consumes", consumesList(consumes));
        }
        m.put("rules", rules == null ? List.of() : rules);
        m.put("last_synced_sha", head);
        return m;
    }

    static List<Map<String, Object>> consumesList(List<RepoScanner.ConsumedApi> consumes) {
        List<Map<String, Object>> out = new ArrayList<>();
        consumes.forEach(c -> out.add(Json.map("service", c.service(), "api", c.api(), "via", c.via())));
        return out;
    }

    // ------------------------------------------------------------------ facts for prompts

    private static String facts(RepoScan scan) {
        StringBuilder sb = new StringBuilder();
        sb.append("Base package: ").append(scan.basePackage().isEmpty() ? "(none)" : scan.basePackage()).append('\n');
        sb.append("Layers found: ").append(scan.layers()).append('\n');
        sb.append("Build files: ").append(scan.buildFiles()).append('\n');
        sb.append("Modules (name -> path globs):\n");
        scan.moduleGlobs().forEach((m, g) -> sb.append("- ").append(m).append(" -> ").append(g).append('\n'));
        sb.append("\nClasses by module:\n");
        for (String module : scan.moduleGlobs().keySet()) {
            sb.append("## ").append(module).append('\n');
            for (JavaClassInfo c : scan.classesIn(module)) {
                sb.append("- ").append(c.name()).append(" [").append(c.role()).append("] ").append(c.path());
                if (!c.endpoints().isEmpty()) {
                    sb.append(" provides ").append(c.endpoints());
                }
                if (!c.consumes().isEmpty()) {
                    sb.append(" consumes ").append(c.consumes().stream().map(x -> x.service() + " " + x.api()).toList());
                }
                sb.append('\n');
                if (sb.length() > 25_000) {
                    sb.append("... (truncated)\n");
                    return sb.toString();
                }
            }
        }
        if (scan.classes().isEmpty()) {
            sb.append("Files:\n");
            scan.allPaths().stream().limit(300).forEach(p -> sb.append("- ").append(p).append('\n'));
        }
        return sb.toString();
    }

    private static String moduleFacts(String module, List<String> globs, List<JavaClassInfo> classes, RepoScan scan) {
        StringBuilder sb = new StringBuilder("Module: ").append(module).append("\nPaths: ").append(globs).append('\n');
        sb.append("Provides: ").append(scan.provided(classes)).append('\n');
        sb.append("Consumes: ").append(scan.consumed(classes).stream().map(c -> c.service() + " " + c.api()).toList()).append('\n');
        sb.append("Classes:\n");
        for (JavaClassInfo c : classes) {
            sb.append("- ").append(c.name()).append(" [").append(c.role()).append("] methods ").append(c.methods()).append('\n');
        }
        return sb.toString();
    }

    private static void collectGaps(List<DraftService.GapSeed> out, String docPath, List<GapItem> gaps) {
        if (gaps == null) {
            return;
        }
        for (GapItem g : gaps) {
            if (g == null || g.question() == null || g.question().isBlank()) {
                continue;
            }
            GapType type;
            try {
                type = GapType.valueOf(String.valueOf(g.type()).trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                type = GapType.DOUBT;
            }
            out.add(new DraftService.GapSeed(docPath, type, g.question()));
        }
    }
}
