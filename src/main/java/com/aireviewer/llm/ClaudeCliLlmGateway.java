package com.aireviewer.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Uses the Claude Code CLI that is already logged in on this machine (`claude -p`).
 * Runs in an empty temp directory so the CLI has no project files to act on.
 */
@Component
@ConditionalOnProperty(name = "app.llm.provider", havingValue = "claude-cli", matchIfMissing = true)
public class ClaudeCliLlmGateway implements LlmGateway {

    private final String command;
    private final String model;
    private final int timeoutSeconds;
    private final ObjectMapper mapper;

    public ClaudeCliLlmGateway(@Value("${app.llm.claude-cli.command:claude}") String command,
                               @Value("${app.llm.claude-cli.model:sonnet}") String model,
                               @Value("${app.llm.claude-cli.timeout-seconds:600}") int timeoutSeconds,
                               ObjectMapper mapper) {
        this.command = command;
        this.model = model;
        this.timeoutSeconds = timeoutSeconds;
        this.mapper = mapper;
    }

    @Override
    public LlmResult complete(String system, String prompt) {
        Path workDir = null;
        Path out = null;
        Path err = null;
        try {
            workDir = Files.createTempDirectory("aireview-llm-");
            out = Files.createTempFile("aireview-llm-", ".out");
            err = Files.createTempFile("aireview-llm-", ".err");
            String full = "<instructions>\n" + system + "\n</instructions>\n\n" + prompt;
            ProcessBuilder pb = new ProcessBuilder(command, "-p", full, "--model", model, "--output-format", "json");
            pb.directory(workDir.toFile());
            Map<String, String> env = pb.environment();
            env.put("CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC", "1");
            env.put("DISABLE_TELEMETRY", "1");
            env.put("DISABLE_ERROR_REPORTING", "1");
            env.put("DISABLE_AUTOUPDATER", "1");
            removeIfBlank(env, "ANTHROPIC_API_KEY");
            removeIfBlank(env, "CLAUDE_CODE_OAUTH_TOKEN");
            pb.redirectOutput(out.toFile());
            pb.redirectError(err.toFile());
            Process process = pb.start();
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new LlmException("claude -p did not answer within " + timeoutSeconds + "s");
            }
            String stdout = Files.readString(out);
            if (process.exitValue() != 0) {
                String stderr = Files.readString(err);
                throw new LlmException("claude -p failed (exit " + process.exitValue() + "): " + snippet(stderr.isBlank() ? stdout : stderr));
            }
            JsonNode n = mapper.readTree(stdout);
            if (n.path("is_error").asBoolean(false)) {
                throw new LlmException("claude -p returned an error: " + snippet(n.path("result").asText()));
            }
            JsonNode usage = n.path("usage");
            int tokens = usage.path("input_tokens").asInt() + usage.path("output_tokens").asInt()
                    + usage.path("cache_creation_input_tokens").asInt() + usage.path("cache_read_input_tokens").asInt();
            return new LlmResult(n.path("result").asText(""), tokens);
        } catch (IOException e) {
            throw new LlmException("Could not run claude CLI: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Interrupted while waiting for claude CLI");
        } finally {
            deleteQuietly(out);
            deleteQuietly(err);
            deleteQuietly(workDir);
        }
    }

    @Override
    public String modelName() {
        return "claude-cli:" + model;
    }

    private static void removeIfBlank(Map<String, String> env, String key) {
        String v = env.get(key);
        if (v != null && v.isBlank()) {
            env.remove(key);
        }
    }

    private static String snippet(String s) {
        String t = s == null ? "" : s.replace('\n', ' ').trim();
        return t.length() > 300 ? t.substring(0, 300) : t;
    }

    private static void deleteQuietly(Path p) {
        if (p == null) {
            return;
        }
        try {
            Files.deleteIfExists(p);
        } catch (IOException ignored) {
            // temp file cleanup is best effort
        }
    }
}
