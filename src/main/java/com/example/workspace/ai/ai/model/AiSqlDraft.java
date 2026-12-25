package com.example.workspace.ai.ai.model;

import java.util.List;
import java.util.Map;

public record AiSqlDraft(
        String sql,
        Map<String, Object> parameters,
        String intent,
        String title,
        String explanation,
        String responseType,
        List<String> groupBy,
        List<String> metrics,
        boolean needsClarification,
        String clarificationQuestion,
        List<Map<String, String>> followUps) {
}
