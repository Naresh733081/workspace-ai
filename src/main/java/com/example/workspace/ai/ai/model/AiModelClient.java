package com.example.workspace.ai.ai.model;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;

/** Provider-neutral port used by the current /ai/model/chat application flow. */
public interface AiModelClient {
    record Reply(JsonNode json, String model) { }

    class ModelBusyException extends AiModelException {
        public ModelBusyException() {
            super("All configured AI models are busy");
        }
    }

    Reply generateJson(String systemInstruction, String userPrompt, List<Map<String, Object>> attempts);
    String provider();
}
