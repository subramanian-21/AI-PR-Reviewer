package com.aireviewer.llm;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/** Deployed build: Spring AI ChatModel backed by Ollama. Messages are passed as-is (no prompt templating). */
@Component
@ConditionalOnProperty(name = "app.llm.provider", havingValue = "ollama")
public class OllamaLlmGateway implements LlmGateway {

    private final ChatModel chatModel;
    private final String model;

    public OllamaLlmGateway(ChatModel chatModel, @Value("${spring.ai.ollama.chat.options.model:qwen2.5-coder:7b}") String model) {
        this.chatModel = chatModel;
        this.model = model;
    }

    @Override
    public LlmResult complete(String system, String prompt) {
        ChatResponse response = chatModel.call(new Prompt(List.of(new SystemMessage(system), new UserMessage(prompt))));
        if (response == null || response.getResult() == null) {
            throw new LlmException("Ollama returned no result");
        }
        String text = response.getResult().getOutput().getText();
        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        int tokens = usage == null || usage.getTotalTokens() == null ? 0 : usage.getTotalTokens();
        return new LlmResult(text == null ? "" : text, tokens);
    }

    @Override
    public String modelName() {
        return "ollama:" + model;
    }
}
