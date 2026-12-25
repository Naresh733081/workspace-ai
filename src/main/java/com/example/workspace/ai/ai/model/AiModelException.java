package com.example.workspace.ai.ai.model;

public class AiModelException extends RuntimeException {
    public AiModelException(String message) {
        super(message);
    }

    public AiModelException(String message, Throwable cause) {
        super(message, cause);
    }
}
