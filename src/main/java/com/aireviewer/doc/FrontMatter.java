package com.aireviewer.doc;

import com.aireviewer.common.util.Json;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/** Reads/writes the "ai-review" YAML front matter at the top of each doc file. */
public final class FrontMatter {

    private static final YAMLMapper YAML = YAMLMapper.builder()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
            .build();

    private FrontMatter() {
    }

    public record Parsed(Map<String, Object> meta, String body) {
    }

    public static Parsed parse(String content) {
        if (content == null) {
            return new Parsed(new LinkedHashMap<>(), "");
        }
        String c = content.replace("\r\n", "\n");
        if (!c.startsWith("---\n")) {
            return new Parsed(new LinkedHashMap<>(), c);
        }
        int end = c.indexOf("\n---", 4);
        if (end < 0) {
            return new Parsed(new LinkedHashMap<>(), c);
        }
        String yaml = c.substring(4, end);
        String body = c.substring(Math.min(c.length(), end + 4)).replaceFirst("^\n+", "");
        try {
            Map<?, ?> root = YAML.readValue(yaml, Map.class);
            Object meta = root == null ? null : root.get("ai-review");
            return new Parsed(Json.asMap(meta), body);
        } catch (JsonProcessingException e) {
            return new Parsed(new LinkedHashMap<>(), body);
        }
    }

    public static String write(Map<String, Object> meta, String body) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("ai-review", meta);
        try {
            return "---\n" + YAML.writeValueAsString(root) + "---\n\n" + (body == null ? "" : body.strip()) + "\n";
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write front matter", e);
        }
    }

    /** Same body, front matter replaced. */
    public static String withMeta(String content, Map<String, Object> meta) {
        return write(meta, parse(content).body());
    }

    public static String toYaml(Object value) {
        try {
            return YAML.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
