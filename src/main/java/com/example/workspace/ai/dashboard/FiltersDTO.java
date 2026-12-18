package com.example.workspace.ai.dashboard;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@AllArgsConstructor
@Data
public class FiltersDTO {
    String fromDate;
    String toDate;
    List<Integer> sanctionDept;
    List<Integer> executionDept;
    List<String> scheme;
    List<String> fundType;
    List<String> ddo;
    String status;
    List<String> billType;
    List<String> hoa;
    Boolean applyFilters;
    Boolean applyAggDate;
    LocalDate aggFromDate;
    LocalDate aggToDate;
    String vendorCode;
    Boolean applyWfcAmountRange;
    Long wfcFromAmount;
    Long wfcToAmount;
}
