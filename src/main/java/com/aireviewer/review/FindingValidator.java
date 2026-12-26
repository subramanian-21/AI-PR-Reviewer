package com.aireviewer.review;

import com.aireviewer.common.enums.FindingCategory;
import com.aireviewer.common.enums.Severity;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.Finding;
import com.aireviewer.llm.LlmModels.RawEvidence;
import com.aireviewer.llm.LlmModels.RawFinding;

import java.util.*;

/**
 * Guards against hallucinated findings: the file must be part of the review, the line must exist,
 * and at least one evidence snippet must really appear in the code (or doc) it cites.
 */
public final class FindingValidator {

    private FindingValidator() {
    }

    /**
     * @param fileContents path -> new file content (changed files + files read as context)
     * @param docContents  doc path -> doc content (evidence may quote a doc rule)
     * @param diffLines    path -> commentable lines
     */
    public static Finding validate(RawFinding raw, Map<String, String> fileContents, Map<String, String> docContents,
                                   Map<String, DiffLines.Lines> diffLines, double threshold) {
        if (raw == null || raw.file() == null || raw.message() == null || raw.message().isBlank()) {
            return null;
        }
        String path = raw.file().replaceFirst("^/+", "");
        String content = fileContents.get(path);
        if (content == null) {
            return null;
        }
        double confidence = raw.confidence() == null ? 0.5 : raw.confidence();
        if (confidence < threshold) {
            return null;
        }
        String[] lines = content.split("\n", -1);
        int line = raw.line() == null ? 0 : raw.line();
        if (line < 1 || line > lines.length) {
            return null;
        }
        List<Map<String, Object>> evidence = new ArrayList<>();
        boolean verified = false;
        if (raw.evidence() != null) {
            for (RawEvidence e : raw.evidence()) {
                if (e == null || e.snippet() == null || e.snippet().isBlank()) {
                    continue;
                }
                String where = e.file() == null ? path : e.file().replaceFirst("^/+", "");
                String source = fileContents.containsKey(where) ? fileContents.get(where) : docContents.get(where);
                boolean found = source != null && normalize(source).contains(normalize(e.snippet()));
                verified |= found;
                evidence.add(Json.map("file", where, "line", e.line(), "snippet", Json.truncate(e.snippet(), 500), "verified", found));
            }
        }
        if (!verified) {
            return null;
        }
        Finding f = new Finding();
        f.setFilePath(path);
        f.setStartLine(line);
        Integer end = raw.endLine();
        f.setEndLine(end != null && end >= line && end <= lines.length ? end : null);
        f.setSeverity(severity(raw.severity()));
        f.setCategory(category(raw.category()));
        f.setMessage(raw.message().trim());
        f.setSuggestion(raw.suggestion());
        f.setEvidence(evidence);
        f.setConfidence(confidence);
        DiffLines.Lines dl = diffLines.get(path);
        f.setInDiff(dl != null && dl.commentable().contains(line));
        return f;
    }

    public static List<Finding> dedupe(List<Finding> findings) {
        Map<String, Finding> unique = new LinkedHashMap<>();
        for (Finding f : findings) {
            String key = f.getFilePath() + ":" + f.getStartLine() + ":" + f.getCategory();
            Finding prev = unique.get(key);
            if (prev == null || f.getSeverity().getCode() > prev.getSeverity().getCode()) {
                unique.put(key, f);
            }
        }
        return new ArrayList<>(unique.values());
    }

    private static String normalize(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }

    private static Severity severity(String s) {
        try {
            return Severity.valueOf(String.valueOf(s).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Severity.MEDIUM;
        }
    }

    private static FindingCategory category(String s) {
        try {
            return FindingCategory.valueOf(String.valueOf(s).trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            return FindingCategory.BUG;
        }
    }
}
