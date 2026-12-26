package com.aireviewer.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Service;

/** Text and JSON calls on top of whichever {@link LlmGateway} is active. */
@Service
@RequiredArgsConstructor
public class LlmService {

    private final LlmGateway gateway;
    private final ObjectMapper mapper;

    public String text(String system, String prompt, TokenUsage usage) {
        LlmGateway.LlmResult r = gateway.complete(system, prompt);
        usage.add(r.tokens());
        return r.text().trim();
    }

    /** Asks for JSON matching the type's schema; retries once if the reply is not valid JSON. */
    public <T> T json(String system, String prompt, Class<T> type, TokenUsage usage) {
        String format = new BeanOutputConverter<>(type).getFormat();
        String full = prompt + "\n\n" + format;
        String lastError = "";
        for (int attempt = 0; attempt < 2; attempt++) {
            String p = attempt == 0 ? full : full + "\n\nYour previous reply was not valid JSON (" + lastError + "). Reply with ONLY the JSON object.";
            LlmGateway.LlmResult r = gateway.complete(system, p);
            usage.add(r.tokens());
            try {
                return mapper.readValue(extractJson(r.text()), type);
            } catch (JsonProcessingException e) {
                lastError = e.getOriginalMessage();
            }
        }
        throw new LlmException("The model did not return valid JSON: " + lastError);
    }

    public String modelName() {
        return gateway.modelName();
    }

    static String extractJson(String text) {
        String t = text == null ? "" : text.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            t = nl > 0 ? t.substring(nl + 1) : t;
            int fence = t.lastIndexOf("```");
            if (fence >= 0) {
                t = t.substring(0, fence);
            }
        }
        int start = t.indexOf('{');
        int end = t.lastIndexOf('}');
        return start >= 0 && end > start ? t.substring(start, end + 1) : t;
    }
}
