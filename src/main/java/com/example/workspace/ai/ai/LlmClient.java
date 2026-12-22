package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;

/** Anything that can turn a question into a small JSON object. Implementations: OllamaClient (default), OpenAiCompatClient. */
public interface LlmClient {
    JsonNode interpret(String systemPrompt, String question, String context);
    String model();
}