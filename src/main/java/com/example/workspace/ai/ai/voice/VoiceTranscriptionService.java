package com.example.workspace.ai.ai.voice;

import com.example.workspace.ai.ai.model.AiModelChatAuditRepository;
import com.example.workspace.ai.ai.model.AiModelProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@ConditionalOnExpression("'${app.ai.model.enabled:false}' == 'true' && '${app.ai.model.provider:google}' == 'google'")
public class VoiceTranscriptionService {
    private static final Logger log = LoggerFactory.getLogger(VoiceTranscriptionService.class);
    private static final Logger trace = LoggerFactory.getLogger("ai.trace");
    private static final long MAX_AUDIO_BYTES = 2 * 1024 * 1024;
    private static final int ATTEMPTS_PER_MODEL = 2;
    private static final Set<Integer> TEMPORARY_FAILURES = Set.of(429, 502, 503, 504);
    // Browser recording type -> type accepted by Gemini. Safari records audio/mp4.
    private static final Map<String, String> AUDIO_TYPES = Map.of(
            "audio/webm", "audio/webm", "audio/ogg", "audio/ogg", "audio/mp4", "audio/m4a",
            "audio/m4a", "audio/m4a", "audio/wav", "audio/wav", "audio/mpeg", "audio/mpeg");
    private static final String PROMPT = """
            Transcribe the audio in the language that is spoken. Do not translate.
            Keep English words and terms such as DDO, HOA, MBook, NIDHI, CFMS, SAP and WFC in English.
            Write numbers and bill numbers as digits. If there is no speech, return nothing.
            """;

    /** {@code text} is empty when nothing could be transcribed; {@code message} then says why. */
    public record Transcription(String text, String message) { }

    private final RestClient client;
    private final AiModelProperties properties;
    private final AiModelChatAuditRepository auditRepository;
    private final List<String> models;

    public VoiceTranscriptionService(RestClient googleAiRestClient, AiModelProperties properties,
                                     AiModelChatAuditRepository auditRepository,
                                     @Value("${app.ai.voice.models:gemini-transcribe-1,gemini-3.5-flash-lite}")
                                     List<String> models) {
        this.client = googleAiRestClient;
        this.properties = properties;
        this.auditRepository = auditRepository;
        this.models = models;
    }

    public Transcription transcribe(byte[] audio, String contentType, String conversationId, String username) {
        String type = contentType.split(";")[0].trim().toLowerCase();    // drops ";codecs=opus"
        if (audio.length == 0) return new Transcription("", "The recording is empty. Please try again.");
        if (audio.length > MAX_AUDIO_BYTES) {
            return new Transcription("", "The recording is too long. Please keep it under a minute.");
        }
        if (!AUDIO_TYPES.containsKey(type)) {
            return new Transcription("", "This browser's audio format is not supported.");
        }

        long started = System.currentTimeMillis();
        List<Map<String, Object>> attempts = new ArrayList<>();
        String text = "";
        String model = null;
        String status = "MODEL_ERROR";
        String message = "I couldn't convert that recording to text. Please try again or type your question.";

        try {
            Map<String, Object> body = Map.of("contents", List.of(Map.of("parts", List.of(
                    Map.of("text", PROMPT),
                    Map.of("inline_data", Map.of(
                            "mime_type", AUDIO_TYPES.get(type),
                            "data", Base64.getEncoder().encodeToString(audio)))))));

            boolean stop = false;
            for (int m = 0; m < models.size() && text.isEmpty() && !stop; m++) {
                String candidate = models.get(m).trim();
                for (int tryNumber = 1; tryNumber <= ATTEMPTS_PER_MODEL; tryNumber++) {
                    Map<String, Object> attempt = new LinkedHashMap<>();
                    attempt.put("model", candidate);
                    attempts.add(attempt);
                    int httpStatus = 0;
                    try {
                        JsonNode response = client.post()
                                .uri(uriBuilder -> uriBuilder.path("/v1beta/models/{model}:generateContent")
                                        .build(candidate))
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("x-goog-api-key", properties.apiKey())
                                .body(body)
                                .retrieve()
                                .body(JsonNode.class);
                        StringBuilder transcript = new StringBuilder();
                        if (response != null) {
                            for (JsonNode part : response.path("candidates").path(0).path("content").path("parts")) {
                                if (!part.path("thought").asBoolean(false)) {
                                    transcript.append(part.path("text").asText(""));
                                }
                            }
                        }
                        text = transcript.toString().trim();
                        if (!text.isEmpty()) model = candidate;
                        break;      // an empty transcript moves on to the next model
                    } catch (RestClientResponseException ex) {
                        httpStatus = ex.getStatusCode().value();
                        attempt.put("httpStatus", httpStatus);
                        String errorBody = ex.getResponseBodyAsString();
                        attempt.put("error", errorBody.substring(0, Math.min(errorBody.length(), 500)));
                    } catch (RestClientException ex) {
                        attempt.put("error", ex.toString());
                        stop = true;    // timeouts and network errors would only keep the user waiting
                        break;
                    } finally {
                        trace.info("VOICE conversationId={} attempt={}", conversationId, attempt);
                    }

                    if (httpStatus == 404) break;                   // model not available for this key
                    if (!TEMPORARY_FAILURES.contains(httpStatus)) {
                        stop = true;                                // invalid request: another model won't help
                        break;
                    }
                    if (tryNumber < ATTEMPTS_PER_MODEL) Thread.sleep(500L * tryNumber);
                }
            }

            if (!text.isEmpty()) {
                status = "OK";
                message = null;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.error("Transcription failed, conversationId={}", conversationId, ex);
        }

        // The audio itself is not stored.
        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("conversation_id", conversationId);
        audit.put("username", username);
        audit.put("question", text);
        audit.put("model", model);
        audit.put("attempts", attempts);
        audit.put("status", status);
        audit.put("source", "VOICE");
        audit.put("duration_ms", System.currentTimeMillis() - started);
        auditRepository.save(audit);

        return new Transcription(text, message);
    }
}
