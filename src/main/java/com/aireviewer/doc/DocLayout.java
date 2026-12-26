package com.aireviewer.doc;

import com.aireviewer.common.enums.DocType;

import java.util.Locale;

/** Layout of a repo's doc set inside the configured branch + folder. */
public final class DocLayout {

    public static final String ARCHITECTURE = "ARCHITECTURE.md";
    public static final String CODE_STRUCTURE = "CODE_STRUCTURE.md";
    public static final String DESIGNS_DIR = "designs/";
    public static final String SPECS_DIR = "specs/";
    public static final String SCHEMA_FILE = ".schema.yml";

    private DocLayout() {
    }

    public static String designPath(String module) {
        return DESIGNS_DIR + slug(module) + ".md";
    }

    public static String specPath(String module) {
        return SPECS_DIR + slug(module) + ".md";
    }

    public static String slug(String s) {
        String out = s == null ? "module" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return out.isEmpty() ? "module" : out;
    }

    /** Type implied by the path, used when front matter is missing or invalid. */
    public static DocType typeForPath(String rel) {
        if (ARCHITECTURE.equals(rel)) {
            return DocType.OVERVIEW;
        }
        if (CODE_STRUCTURE.equals(rel)) {
            return DocType.CODE_STRUCTURE;
        }
        if (rel.startsWith(DESIGNS_DIR)) {
            return DocType.DESIGN;
        }
        if (rel.startsWith(SPECS_DIR)) {
            return DocType.FUNCTIONAL_SPEC;
        }
        return null;
    }

    public static boolean isDocFile(String rel) {
        return rel.endsWith(".md") && typeForPath(rel) != null;
    }
}
