package com.example.workspace.ai.ai.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@Component
@ConditionalOnProperty(name = "app.ai.model.enabled", havingValue = "true")
public class GoogleAiClient {
    private static final Logger trace = LoggerFactory.getLogger("ai.trace");

    public record Reply(JsonNode json, String model) { }

    /** Every configured model answered 429 (rate limit) or 503 (overloaded). */
    public static class ModelBusyException extends AiModelException {
        public ModelBusyException() {
            super("All Google AI models are busy");
        }
    }

    private final RestClient client;
    private final AiModelProperties properties;
    private final ObjectMapper objectMapper;
    private final List<String> fallbackModels;

    public GoogleAiClient(RestClient googleAiRestClient, AiModelProperties properties, ObjectMapper objectMapper,
                          @Value("${app.ai.model.fallback-models:}") List<String> fallbackModels) {
        this.client = googleAiRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.fallbackModels = fallbackModels;
    }

    /** Tries up to three models. Each try is added to {@code attempts}, including failed ones. */
    public Reply generateJson(String systemInstruction, String userPrompt, List<Map<String, Object>> attempts) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new AiModelException("GOOGLE_AI_API_KEY is not configured");
        }

        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userPrompt)))),
                "generationConfig", Map.of("responseMimeType", "application/json"));

        List<String> models = Stream.concat(Stream.of(properties.model()), fallbackModels.stream())
                .map(String::trim)
                .filter(model -> !model.isEmpty())
                .distinct()
                .limit(3)
                .toList();

        for (String model : models) {
            Map<String, Object> attempt = new LinkedHashMap<>();
            attempt.put("model", model);
            attempts.add(attempt);
            long started = System.currentTimeMillis();
            try {
                JsonNode response = client.post()
                        .uri(uriBuilder -> uriBuilder.path("/v1beta/models/{model}:generateContent").build(model))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-goog-api-key", properties.apiKey())
                        .body(body)
                        .retrieve()
                        .body(JsonNode.class);

                StringBuilder text = new StringBuilder();
                if (response != null) {
                    attempt.put("usage", response.path("usageMetadata"));
                    for (JsonNode part : response.path("candidates").path(0).path("content").path("parts")) {
                        if (!part.path("thought").asBoolean(false)) text.append(part.path("text").asText(""));
                    }
                }
                attempt.put("rawResponse", text.toString());

                // The model may wrap the object in a Markdown fence or a sentence.
                int start = text.indexOf("{");
                int end = text.lastIndexOf("}");
                if (start < 0 || end < start) throw new AiModelException("Google AI did not return a JSON object");
                JsonNode json = objectMapper.readTree(text.substring(start, end + 1));
                attempt.remove("rawResponse");      // the parsed plan is audited separately
                return new Reply(json, model);
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                attempt.put("httpStatus", status);
                String errorBody = ex.getResponseBodyAsString();
                attempt.put("error", errorBody.substring(0, Math.min(errorBody.length(), 500)));
                if (status != 429 && status != 503) {
                    throw new AiModelException("Google AI request failed with HTTP " + status, ex);
                }
            } catch (RestClientException | java.io.IOException ex) {
                attempt.put("error", ex.toString());
                throw new AiModelException("Unable to get a valid reply from Google AI", ex);
            } finally {
                attempt.put("durationMs", System.currentTimeMillis() - started);
                trace.info("MODEL {}", attempt);
            }
        }
        throw new ModelBusyException();
    }
}