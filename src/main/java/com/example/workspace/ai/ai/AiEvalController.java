package com.example.workspace.ai.ai;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Internal endpoints for testing how the model plans queries.
 * Only active in the dev and test Spring profiles. Never expose in production.
 */
@Profile({"local", "dev", "test"})
@RestController
@RequestMapping("/internal/ai-eval")
public class AiEvalController {
    private final AiEvalService eval;

    public AiEvalController(AiEvalService eval) {
        this.eval = eval;
    }

    /** POST a JSON array of EvalCase; runs them one by one and stores results. */
    @PostMapping("/run")
    public Map<String, Object> run(@RequestBody List<EvalCase> cases) {
        UUID runId = eval.run(cases);
        return Map.of("runId", runId, "count", cases.size());
    }

    @GetMapping("/{runId}/summary")
    public List<Map<String, Object>> summary(@PathVariable UUID runId) {
        return eval.summary(runId);
    }

    @GetMapping("/{runId}/mismatches")
    public List<Map<String, Object>> mismatches(@PathVariable UUID runId) {
        return eval.mismatches(runId);
    }

    @GetMapping("/{runId}/overridden")
    public List<Map<String, Object>> overridden(@PathVariable UUID runId) {
        return eval.overridden(runId);
    }
}
