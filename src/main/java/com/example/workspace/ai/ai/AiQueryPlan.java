package com.example.workspace.ai.ai;

import java.util.List;

public record AiQueryPlan(
        String intent,
        String entity,
        Identifiers identifiers,
        Filters filters,
        List<String> metrics,
        List<String> groupBy,
        Sort sort,
        Integer page,
        Integer pageSize,
        String responseType,
        boolean needsClarification,
        String clarificationQuestion) {

    public record Identifiers(
            String billNumber,
            String sapBillNumber,
            String billSeqId,
            String vendorCode) { }

    public record Filters(
            List<String> status,
            String district,
            String ddo,
            String executingDepartment,
            String sanctionDepartment,
            String scheme,
            String fundType,
            String billType,
            String hoa,
            String vendorCode,
            String fromDate,
            String toDate,
            String paidFromDate,
            String paidToDate,
            String minAmount,
            String maxAmount) { }

    public record Sort(String field, String direction) { }
}
