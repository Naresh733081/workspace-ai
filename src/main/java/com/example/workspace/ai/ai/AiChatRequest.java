package com.example.workspace.ai.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiChatRequest(
        @NotBlank @Size(max = 2000) String question,
        @Size(max = 100) String conversationId,
        @Size(max = 12000) String queryState) {
}
