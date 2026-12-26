package com.aireviewer.llm;

/** A chat model backend: the local `claude` CLI during development, Ollama when deployed. */
public interface LlmGateway {

    LlmResult complete(String system, String prompt);

    String modelName();

    record LlmResult(String text, int tokens) {
    }
}
