package com.example.workspace.ai.dashboard;

import java.math.BigDecimal;

public interface InProcessBillsProjection {
    Integer getBlmStatusId();
    String getBlmStatusDesc();
    Long getNoOfBills();
    BigDecimal getGrossAmount();
}