package com.example.workspace.ai.ai;

import java.util.List;
import java.util.Map;

public record AiResponse(
        String conversationId,
        AiResponseType responseType,
        String title,
        String message,
        Object data,
        Map<String, Object> summary,
        Pagination pagination,
        QueryMetadata query,
        List<String> warnings,
        boolean readOnly) {

    public record Pagination(int page, int pageSize, long totalRecords, boolean hasNext) { }

    public record QueryMetadata(
            String intent,
            String entity,
            List<String> statuses,
            List<String> groupBy,
            String fromDate,
            String toDate) { }
}
