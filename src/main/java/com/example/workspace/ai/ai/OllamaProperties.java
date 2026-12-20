package com.example.workspace.ai.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.ai.ollama")
public record OllamaProperties(
        String baseUrl,
        String model,
        Duration connectTimeout,
        Duration readTimeout) {
}
