package com.example.workspace.ai.ai.model;

import com.example.workspace.ai.ai.AiChatRequest;
import com.example.workspace.ai.ai.AiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ai/model")
@ConditionalOnProperty(name = "app.ai.model.enabled", havingValue = "true")
public class GoogleAiSqlController {
    private final GoogleAiSqlService service;

    public GoogleAiSqlController(GoogleAiSqlService service) {
        this.service = service;
    }

    @PostMapping("/chat")
    public ResponseEntity<AiResponse> chat(@Valid @RequestBody AiChatRequest request,
                                           HttpServletRequest httpRequest) {
        return ResponseEntity.ok(service.answer(request, httpRequest));
    }
}
