package com.example.workspace.ai.ai.voice;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ai/voice")
@ConditionalOnExpression("'${app.ai.model.enabled:false}' == 'true' && '${app.ai.model.provider:google}' == 'google'")
public class VoiceTranscriptionController {
    private final VoiceTranscriptionService service;

    public VoiceTranscriptionController(VoiceTranscriptionService service) {
        this.service = service;
    }

    /** The request body is the recording itself, and Content-Type says which audio format it is. */
    @PostMapping(value = "/transcribe", consumes = "audio/*")
    public VoiceTranscriptionService.Transcription transcribe(
            @RequestBody byte[] audio,
            @RequestHeader(HttpHeaders.CONTENT_TYPE) String contentType,
            @RequestParam(required = false) String conversationId,
            HttpServletRequest request) {
        return service.transcribe(audio, contentType, conversationId, request.getRemoteUser());
    }
}
