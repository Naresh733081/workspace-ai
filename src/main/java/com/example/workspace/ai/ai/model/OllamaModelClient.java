package com.example.workspace.ai.ai.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

/** Ollama adapter for the current /ai/model/chat flow. */
@Component
@ConditionalOnExpression("'${app.ai.model.enabled:false}' == 'true' && '${app.ai.model.provider:google}' == 'ollama'")
public class OllamaModelClient implements AiModelClient {
    private final RestClient client;
    private final OllamaModelProperties properties;
    private final ObjectMapper objectMapper;

    public OllamaModelClient(RestClient ollamaRestClient, OllamaModelProperties properties, ObjectMapper objectMapper) {
        this.client = ollamaRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override public String provider() { return "ollama"; }

    @Override
    public AiModelClient.Reply generateJson(String systemInstruction, String userPrompt,
                                            List<Map<String, Object>> attempts) {
        Map<String, Object> attempt = new java.util.LinkedHashMap<>();
        attempt.put("provider", provider());
        attempt.put("model", properties.model());
        attempts.add(attempt);
        long started = System.currentTimeMillis();
        try {
            JsonNode response = client.post().uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", properties.model(), "stream", false, "format", "json",
                            "options", Map.of("temperature", 0),
                            "messages", List.of(Map.of("role", "system", "content", systemInstruction),
                                    Map.of("role", "user", "content", userPrompt))))
                    .retrieve().body(JsonNode.class);
            String content = response == null ? "" : response.path("message").path("content").asText("");
            if (content.isBlank()) throw new AiModelException("Ollama returned an empty response");
            attempt.put("status", "success");
            return new AiModelClient.Reply(objectMapper.readTree(content), properties.model());
        } catch (RestClientException | java.io.IOException ex) {
            attempt.put("error", ex.toString());
            throw new AiModelException("Unable to get a valid reply from Ollama", ex);
        } finally {
            attempt.put("durationMs", System.currentTimeMillis() - started);
        }
    }
}
