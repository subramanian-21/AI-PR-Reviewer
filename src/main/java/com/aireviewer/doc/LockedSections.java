package com.aireviewer.doc;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Human-owned blocks that AI updates must never rewrite. */
public final class LockedSections {

    private static final Pattern BLOCK = Pattern.compile("(?s)<!-- ai-review:locked -->.*?<!-- /ai-review:locked -->");
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+.*$", Pattern.MULTILINE);

    private LockedSections() {
    }

    public static List<String> extract(String content) {
        List<String> out = new ArrayList<>();
        if (content == null) {
            return out;
        }
        Matcher m = BLOCK.matcher(content);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    /** Puts every locked block of oldContent back into newContent (same section if the heading still exists). */
    public static String restore(String oldContent, String newContent) {
        if (newContent == null) {
            return null;
        }
        String result = newContent;
        for (String block : extract(oldContent)) {
            if (result.contains(block)) {
                continue;
            }
            String stripped = BLOCK.matcher(result).replaceAll("");
            String heading = firstHeading(block);
            int idx = heading == null ? -1 : result.indexOf(heading);
            if (idx >= 0 && stripped.contains(heading)) {
                int level = heading.indexOf(' ');
                int end = sectionEnd(result, idx + heading.length(), level);
                result = result.substring(0, idx) + block + "\n\n" + result.substring(end);
            } else {
                result = result.stripTrailing() + "\n\n" + block + "\n";
            }
        }
        return result;
    }

    private static String firstHeading(String block) {
        Matcher m = HEADING.matcher(block);
        return m.find() ? m.group() : null;
    }

    private static int sectionEnd(String text, int from, int level) {
        Matcher m = HEADING.matcher(text);
        int pos = from;
        while (m.find(pos)) {
            if (m.group(1).length() <= level) {
                return m.start();
            }
            pos = m.end();
            if (pos >= text.length()) {
                break;
            }
        }
        return text.length();
    }
}
