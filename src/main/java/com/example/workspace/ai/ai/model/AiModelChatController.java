package com.example.workspace.ai.ai.model;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ai/model")
@ConditionalOnExpression("'${app.ai.model.enabled:false}' == 'true' && ('${app.ai.model.provider:google}' == 'google' || '${app.ai.model.provider:google}' == 'ollama')")
public class AiModelChatController {
    private final AiModelChatService service;

    public AiModelChatController(AiModelChatService service) {
        this.service = service;
    }

    @PostMapping("/chat")
    public ResponseEntity<AiModelChatResponse> chat(@Valid @RequestBody AiModelChatRequest request,
                                           HttpServletRequest httpRequest) {
        return ResponseEntity.ok(service.answer(request, httpRequest));
    }
}
