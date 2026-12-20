package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;

public record AiChatResponse(
        String message,
        String presentation,
        JsonNode intent,
        Object data,
        boolean readOnly,
        String financialYear) {
}
