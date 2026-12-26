package com.aireviewer.llm;

import java.util.List;

/** JSON shapes the model is asked to return. */
public final class LlmModels {

    private LlmModels() {
    }

    public record GapItem(String type, String question) {
    }

    public record DocContent(String body, List<String> rules, List<GapItem> gaps) {
    }

    public record FileUpdate(String path, String content, Boolean delete) {
    }

    public record FileUpdates(String summary, List<FileUpdate> files) {
    }

    public record RawEvidence(String file, Integer line, String snippet) {
    }

    public record RawFinding(String file, Integer line, Integer endLine, String severity, String category, String message,
                             String suggestion, Double confidence, List<RawEvidence> evidence) {
    }

    public record FindingList(List<RawFinding> findings) {
    }

    public record VerifyItem(Integer index, Double confidence, String reason) {
    }

    public record VerifyResult(List<VerifyItem> keep) {
    }

    public record ContextRequest(String tool, String arg) {
    }

    public record ContextRequests(List<ContextRequest> requests) {
    }

    public record ChatAnswer(String answer) {
    }
}
