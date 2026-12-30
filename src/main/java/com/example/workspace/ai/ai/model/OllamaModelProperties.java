package com.example.workspace.ai.ai.model;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.ai.ollama")
public record OllamaModelProperties(
        String baseUrl,
        String model,
        Duration connectTimeout,
        Duration readTimeout) {
}
