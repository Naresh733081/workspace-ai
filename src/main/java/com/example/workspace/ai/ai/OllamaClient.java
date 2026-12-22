package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "ai.provider", havingValue = "ollama", matchIfMissing = true)
public class OllamaClient implements LlmClient {
    private final RestClient client;
    private final OllamaProperties properties;
    private final ObjectMapper objectMapper;

    public OllamaClient(RestClient ollamaRestClient, OllamaProperties properties, ObjectMapper objectMapper) {
        this.client = ollamaRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public JsonNode interpret(String systemPrompt, String question, String context) {
        Map<String, Object> body = Map.of(
                "model", properties.model(),
                "stream", false,
                "format", "json",
                "options", Map.of("temperature", 0),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", "Current query state:\n" + context + "\n\nQuestion:\n" + question)
                )
        );
        try {
            JsonNode response = client.post().uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode content = response == null ? null : response.path("message").path("content");
            if (content == null || content.isMissingNode() || content.asText().isBlank()) {
                throw new AiIntegrationException("Ollama returned an empty response");
            }
            return objectMapper.readTree(content.asText());
        } catch (RestClientException | java.io.IOException ex) {
            throw new AiIntegrationException("Unable to reach Ollama", ex);
        }
    }
}