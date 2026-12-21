package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One test question.
 *
 * @param question      the natural language question
 * @param previousState optional previousQueryState (for follow-up tests); may be null
 * @param expected      optional partial plan; every field listed must match the final plan
 */
public record EvalCase(String question, String previousState, JsonNode expected) { }