package com.example.workspace.ai.dashboard;

import java.math.BigDecimal;

public interface BillsDataProjection {
    Long getDeptId();
    String getDeptCode();
    String getDeptName();
    String getScheme();
    String getBillType();
    String getBillTypeDesc();
    String getDdoCode();
    String getDdoName();
    String getHeadOfAccount();
    String getHoaDesc();
    String getFundingType();
    BigDecimal getTotalBudgetvalue();
    BigDecimal getUnBilledMBookValue();
    Long getTotalBills();
    BigDecimal getTotalBillsValue();
    Long getInProcessBills();
    BigDecimal getInProcessValue();
    Long getApprovedBills();
    BigDecimal getApprovedBillsValue();
    Long getPaidBills();
    BigDecimal getPaidBillsValue();
    Long getUnPaidBills();
    BigDecimal getUnPaidBillsValue();
    String getSlab();
    Integer getSlabId();
    Long getNoOfBills();
    BigDecimal getGrossAmount();
    BigDecimal getDeductions();
    BigDecimal getNetAmount();
    Long getCumulativeBills();
    BigDecimal getCumulativeGrossAmount();
}
