package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * Result of running the planning pipeline WITHOUT executing any SQL.
 *
 * @param path       EXECUTE | CLARIFICATION | UNSUPPORTED | ERROR
 * @param rawPlan    JSON exactly as the model returned it
 * @param parsedPlan rawPlan after normalisation and DTO conversion
 * @param finalPlan  plan after validateAndComplete (rule layer applied); null on ERROR
 * @param warnings   warnings produced by validateAndComplete
 * @param sql        SQL statements that would be executed (not executed)
 * @param llmMs      time spent waiting for Ollama
 * @param error      error message when path == ERROR
 */
public record AiPlanTrace(
        String path,
        JsonNode rawPlan,
        AiQueryPlan parsedPlan,
        AiQueryPlan finalPlan,
        List<String> warnings,
        List<AiBillRepository.SqlSpec> sql,
        long llmMs,
        String error) { }