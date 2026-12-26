package com.aireviewer.sync;

import com.aireviewer.common.util.Glob;
import com.aireviewer.doc.scan.RepoScanner;
import com.aireviewer.doc.scan.RepoScanner.JavaClassInfo;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.DesignDoc;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmModels.ScmFile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Decides whether a code change is an architecture change (docs must be updated) or not (only the SHA moves).
 * Architecture = endpoints provided, APIs consumed, new uncovered code areas, build/dependency changes.
 */
@Component
@RequiredArgsConstructor
public class ArchChangeDetector {

    private static final int MAX_JAVA_FILES = 80;

    private final RepoScanner repoScanner;

    public record ArchChanges(List<String> addedEndpoints, List<String> removedEndpoints,
                              List<String> addedConsumes, List<String> removedConsumes,
                              List<String> uncoveredPaths, List<String> buildFiles, List<String> changedPaths) {

        public boolean isEmpty() {
            return addedEndpoints.isEmpty() && removedEndpoints.isEmpty() && addedConsumes.isEmpty()
                    && removedConsumes.isEmpty() && uncoveredPaths.isEmpty() && buildFiles.isEmpty();
        }

        public boolean touchesContracts() {
            return !addedEndpoints.isEmpty() || !removedEndpoints.isEmpty() || !addedConsumes.isEmpty() || !removedConsumes.isEmpty();
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("addedEndpoints", addedEndpoints);
            m.put("removedEndpoints", removedEndpoints);
            m.put("addedConsumes", addedConsumes);
            m.put("removedConsumes", removedConsumes);
            m.put("uncoveredPaths", uncoveredPaths);
            m.put("buildFiles", buildFiles);
            m.put("changedFiles", changedPaths.size());
            return m;
        }

        public String describe() {
            StringBuilder sb = new StringBuilder();
            line(sb, "New endpoints", addedEndpoints);
            line(sb, "Removed endpoints", removedEndpoints);
            line(sb, "New calls to other services", addedConsumes);
            line(sb, "Removed calls to other services", removedConsumes);
            line(sb, "Code not covered by any doc", uncoveredPaths);
            line(sb, "Build/dependency files changed", buildFiles);
            return sb.toString();
        }

        private static void line(StringBuilder sb, String label, List<String> values) {
            if (!values.isEmpty()) {
                sb.append(label).append(": ").append(values).append('\n');
            }
        }
    }

    public ArchChanges detect(ScmClient client, CodeRepo repo, String baseSha, String headSha, List<ScmFile> files, List<DesignDoc> docs) {
        Set<String> baseEndpoints = new TreeSet<>();
        Set<String> headEndpoints = new TreeSet<>();
        Set<String> baseConsumes = new TreeSet<>();
        Set<String> headConsumes = new TreeSet<>();
        List<String> uncovered = new ArrayList<>();
        List<String> build = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        List<String> specificCovers = new ArrayList<>();
        for (DesignDoc d : docs) {
            List<String> covers = d.getCovers() == null ? List.of() : Arrays.asList(d.getCovers());
            covers.stream().filter(g -> Glob.isSpecific(List.of(g))).forEach(specificCovers::add);
        }
        int javaFiles = 0;
        for (ScmFile f : files) {
            String path = f.path();
            if (path.startsWith(repo.docPrefix())) {
                continue;
            }
            changed.add(path);
            String name = path.substring(path.lastIndexOf('/') + 1);
            if (name.equals("pom.xml") || name.startsWith("build.gradle") || name.equals("package.json") || name.startsWith("settings.gradle")) {
                build.add(path);
            }
            if (f.added() && !specificCovers.isEmpty() && !Glob.matchesAny(specificCovers, path) && !path.contains("/test/")) {
                uncovered.add(path);
            }
            if (path.endsWith(".java") && !path.contains("/test/") && javaFiles++ < MAX_JAVA_FILES) {
                collect(client, repo, f.added() ? null : (f.previousPath() != null ? f.previousPath() : path), baseSha, baseEndpoints, baseConsumes);
                collect(client, repo, f.removed() ? null : path, headSha, headEndpoints, headConsumes);
            }
        }
        return new ArchChanges(diff(headEndpoints, baseEndpoints), diff(baseEndpoints, headEndpoints),
                diff(headConsumes, baseConsumes), diff(baseConsumes, headConsumes),
                uncovered.stream().limit(30).toList(), build, changed);
    }

    /** Endpoints/consumes of one file version (null path = file absent in that version). */
    public JavaClassInfo scanAt(ScmClient client, CodeRepo repo, String path, String sha) {
        if (path == null || sha == null) {
            return null;
        }
        String content = client.fileContent(repo.getFullName(), path, sha);
        return content == null ? null : repoScanner.scanJava(path, content);
    }

    private void collect(ScmClient client, CodeRepo repo, String path, String sha, Set<String> endpoints, Set<String> consumes) {
        JavaClassInfo info = scanAt(client, repo, path, sha);
        if (info != null) {
            endpoints.addAll(info.endpoints());
            info.consumes().forEach(c -> consumes.add(c.service() + " " + c.api()));
        }
    }

    private static List<String> diff(Set<String> a, Set<String> b) {
        List<String> out = new ArrayList<>(a);
        out.removeAll(b);
        return out;
    }
}
