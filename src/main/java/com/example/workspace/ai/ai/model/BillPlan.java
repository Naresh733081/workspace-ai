package com.example.workspace.ai.ai.model;

import java.math.BigDecimal;
import java.util.List;

/** What the user asked for. Gemini fills it, Java turns it into SQL, and the client returns it as queryState. */
public record BillPlan(
        String clarification,
        String message,             // one sentence written by the model, without numbers from the data
        String view,                // DETAILS, SUMMARY or GROUPED
        String status,              // GENERATED, DRAFT, INPROCESS, APPROVED, PAID or UNPAID
        String billNumber,
        String sapBillNumber,
        String contractor,
        String executingDepartment,
        String sanctionDepartment,
        String district,
        String ddo,
        String scheme,
        String fundType,
        String headOfAccount,
        String billType,            // main_type code or main_type_desc name
        String dateField,           // CREATED, APPROVED or PAYMENT
        String fromDate,
        String toDate,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        List<String> groupBy,
        List<String> extraFields,   // extra column sets for DETAILS
        String sortBy,              // DATE, COUNT, GROSS_AMOUNT, NET_AMOUNT or DEDUCTION
        String sortDirection,
        Integer topN,
        String chart,               // BAR_CHART, PIE_CHART or LINE_CHART
        List<String> followUps,     // next questions suggested by the model
        Integer page,
        Integer pageSize) {

    /** Models often send "" or "null" for "not asked". */
    public BillPlan {
        clarification = clean(clarification);
        message = clean(message);
        view = clean(view);
        status = clean(status);
        billNumber = clean(billNumber);
        sapBillNumber = clean(sapBillNumber);
        contractor = clean(contractor);
        executingDepartment = clean(executingDepartment);
        sanctionDepartment = clean(sanctionDepartment);
        district = clean(district);
        ddo = clean(ddo);
        scheme = clean(scheme);
        fundType = clean(fundType);
        headOfAccount = clean(headOfAccount);
        billType = clean(billType);
        dateField = clean(dateField);
        fromDate = clean(fromDate);
        toDate = clean(toDate);
        sortBy = clean(sortBy);
        sortDirection = clean(sortDirection);
        chart = clean(chart);
        groupBy = groupBy == null ? List.of() : groupBy;
        extraFields = extraFields == null ? List.of() : extraFields;
        followUps = followUps == null ? List.of() : followUps;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() || value.equalsIgnoreCase("null") ? null : value.trim();
    }

    /** A copy with the values the server is allowed to correct. */
    public BillPlan corrected(String message, String view, List<String> extraFields, String chart,
                              List<String> followUps, int page, int pageSize) {
        return new BillPlan(clarification, message, view, status, billNumber, sapBillNumber, contractor,
                executingDepartment, sanctionDepartment, district, ddo, scheme, fundType, headOfAccount, billType, dateField,
                fromDate, toDate, minAmount, maxAmount, groupBy, extraFields, sortBy, sortDirection, topN, chart,
                followUps, page, pageSize);
    }
}