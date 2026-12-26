package com.aireviewer.review;

import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses a unified diff patch: which new-file lines can carry an inline comment (RIGHT side). */
public final class DiffLines {

    private static final Pattern HUNK = Pattern.compile("^@@ -\\d+(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@");

    private DiffLines() {
    }

    public record Lines(Set<Integer> added, Set<Integer> commentable) {
    }

    public static Lines parse(String patch) {
        Set<Integer> added = new TreeSet<>();
        Set<Integer> commentable = new TreeSet<>();
        if (patch == null) {
            return new Lines(added, commentable);
        }
        int line = 0;
        for (String l : patch.split("\n", -1)) {
            Matcher m = HUNK.matcher(l);
            if (m.find()) {
                line = Integer.parseInt(m.group(1));
                continue;
            }
            if (line == 0 || l.startsWith("\\")) {
                continue;
            }
            if (l.startsWith("+")) {
                added.add(line);
                commentable.add(line);
                line++;
            } else if (l.startsWith("-")) {
                // removed line: no new-file line number
            } else {
                commentable.add(line);
                line++;
            }
        }
        return new Lines(added, commentable);
    }
}
