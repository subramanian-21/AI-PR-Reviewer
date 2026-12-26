package com.aireviewer.common.util;

import java.util.Locale;

/** Normalised "METHOD /path" strings used for provides/consumes matching across repos. */
public final class ApiRef {

    private ApiRef() {
    }

    public static String of(String method, String path) {
        String m = method == null || method.isBlank() ? "ANY" : method.trim().toUpperCase(Locale.ROOT);
        return m + " " + normalizePath(path);
    }

    public static String normalizePath(String path) {
        String p = path == null ? "" : path.trim();
        int q = p.indexOf('?');
        if (q >= 0) {
            p = p.substring(0, q);
        }
        p = p.replaceAll("/{2,}", "/");
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        if (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    /** Key used for comparisons: path variables collapsed so {id} matches {orderId}. */
    public static String key(String api) {
        if (api == null) {
            return "";
        }
        String a = api.trim();
        int space = a.indexOf(' ');
        String method = space > 0 ? a.substring(0, space) : "ANY";
        String path = space > 0 ? a.substring(space + 1) : a;
        return method.toUpperCase(Locale.ROOT) + " " + normalizePath(path).replaceAll("\\{[^}]*}", "{}");
    }

    public static boolean same(String a, String b) {
        String ka = key(a);
        String kb = key(b);
        if (ka.equals(kb)) {
            return true;
        }
        String pa = ka.substring(ka.indexOf(' ') + 1);
        String pb = kb.substring(kb.indexOf(' ') + 1);
        return pa.equals(pb) && (ka.startsWith("ANY ") || kb.startsWith("ANY "));
    }
}
