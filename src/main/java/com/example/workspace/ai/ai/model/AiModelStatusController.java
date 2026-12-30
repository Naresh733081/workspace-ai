package com.example.workspace.ai.ai.model;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Small, non-secret view of the model wiring currently selected by configuration. */
@RestController
@RequestMapping("/ai/model")
public class AiModelStatusController {
    private final AiModelProperties modelProperties;
    private final OllamaModelProperties ollamaProperties;

    public AiModelStatusController(AiModelProperties modelProperties, OllamaModelProperties ollamaProperties) {
        this.modelProperties = modelProperties;
        this.ollamaProperties = ollamaProperties;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        String provider = normalizedProvider();
        String model = "ollama".equals(provider) ? ollamaProperties.model() : modelProperties.model();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", modelProperties.enabled());
        result.put("provider", provider);
        result.put("model", model);
        result.put("chatEndpoint", modelProperties.enabled() ? "/ai/model/chat" : null);
        result.put("registeredClient", modelProperties.enabled() && SetOfProviders.contains(provider));
        return result;
    }

    private String normalizedProvider() {
        String provider = modelProperties.provider();
        return provider == null || provider.isBlank() ? "google" : provider.trim().toLowerCase();
    }

    private static final class SetOfProviders {
        private static boolean contains(String provider) {
            return "google".equals(provider) || "ollama".equals(provider);
        }
    }
}
