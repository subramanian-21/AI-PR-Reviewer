package com.aireviewer.common.util;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Path glob matching for doc "covers" and "ignore" lists (e.g. src/main/java/com/shop/payment/**). */
public final class Glob {

    private static final Map<String, PathMatcher> CACHE = new ConcurrentHashMap<>();

    private Glob() {
    }

    public static boolean matches(String glob, String path) {
        if (glob == null || glob.isBlank() || path == null) {
            return false;
        }
        String g = glob.trim();
        if ("**".equals(g) || "**/*".equals(g)) {
            return true;
        }
        try {
            PathMatcher matcher = CACHE.computeIfAbsent(g, k -> FileSystems.getDefault().getPathMatcher("glob:" + k));
            return matcher.matches(Path.of(path));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static boolean matchesAny(Collection<String> globs, String path) {
        if (globs == null) {
            return false;
        }
        for (String g : globs) {
            if (matches(g, path)) {
                return true;
            }
        }
        return false;
    }

    /** True if the globs are specific (not a catch-all like "**"). */
    public static boolean isSpecific(Collection<String> globs) {
        return globs != null && globs.stream().anyMatch(g -> !"**".equals(g.trim()) && !"**/*".equals(g.trim()));
    }
}
