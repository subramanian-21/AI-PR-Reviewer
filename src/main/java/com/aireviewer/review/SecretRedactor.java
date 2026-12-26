package com.aireviewer.review;

import java.util.List;
import java.util.regex.Pattern;

/** Masks obvious secrets before any code is sent to the LLM. */
public final class SecretRedactor {

    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("(?i)((?:password|passwd|secret|api[_-]?key|token|access[_-]?key|private[_-]?key)\\s*[:=]\\s*[\"']?)([^\"'\\s]{6,})"),
            Pattern.compile("()(gh[pousr]_[A-Za-z0-9]{20,})"),
            Pattern.compile("()(AKIA[0-9A-Z]{16})"),
            Pattern.compile("()(sk-[A-Za-z0-9_-]{20,})"),
            Pattern.compile("()(xox[baprs]-[A-Za-z0-9-]{10,})"),
            Pattern.compile("()(-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----)"));

    private SecretRedactor() {
    }

    public static String redact(String text) {
        if (text == null) {
            return null;
        }
        String out = text;
        for (Pattern p : PATTERNS) {
            out = p.matcher(out).replaceAll("$1[REDACTED]");
        }
        return out;
    }
}
