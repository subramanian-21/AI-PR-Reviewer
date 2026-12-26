package com.aireviewer.doc;

import com.aireviewer.doc.scan.RepoScanner;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Picks which source files are downloaded and how much of them goes into a prompt. */
public final class SourceExcerpts {

    private static final Set<String> SOURCE_EXT = Set.of(".java", ".kt", ".kts", ".groovy", ".scala", ".js", ".ts", ".tsx", ".jsx",
            ".py", ".go", ".rb", ".cs", ".php", ".rs", ".sql", ".xml", ".gradle", ".yml", ".yaml", ".properties", ".json", ".md");
    private static final int PER_FILE_CHARS = 6000;

    private SourceExcerpts() {
    }

    public static boolean isSource(String path, String docPrefix) {
        if (path.startsWith(".") || path.contains("/.") || path.contains("node_modules/") || path.contains("/target/")
                || path.contains("/build/") || path.contains("/dist/") || (docPrefix != null && path.startsWith(docPrefix))) {
            return false;
        }
        if (path.endsWith("package-lock.json") || path.endsWith(".min.js")) {
            return false;
        }
        int dot = path.lastIndexOf('.');
        return dot >= 0 && SOURCE_EXT.contains(path.substring(dot));
    }

    /** Concatenates files (controllers and services first) until the budget is used. */
    public static String build(Map<String, String> sources, List<RepoScanner.JavaClassInfo> classes, int budget) {
        List<String> ordered = new ArrayList<>();
        if (classes != null && !classes.isEmpty()) {
            classes.stream()
                    .sorted((a, b) -> Integer.compare(RepoScanner.roleRank(a.role()), RepoScanner.roleRank(b.role())))
                    .forEach(c -> ordered.add(c.path()));
        } else {
            ordered.addAll(sources.keySet());
        }
        StringBuilder sb = new StringBuilder();
        for (String path : ordered) {
            String content = sources.get(path);
            if (content == null) {
                continue;
            }
            String chunk = content.length() > PER_FILE_CHARS ? content.substring(0, PER_FILE_CHARS) + "\n// ... truncated" : content;
            if (sb.length() + chunk.length() + path.length() + 20 > budget) {
                break;
            }
            sb.append("### ").append(path).append("\n```\n").append(chunk).append("\n```\n\n");
        }
        return sb.toString();
    }
}
