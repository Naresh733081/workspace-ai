package com.example.workspace.ai.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public interface BillReport {

    String getDistrictName();

    Long getAsNo();

    Long getTechSanNo();
    String getTsWorkName();
    BigDecimal getTsAmount();

    Long getAggNo();
    String getBillNo();
    //String getBillStatus();
    String getBillStatusDesc();
    //String getMainType();
    String getMainTypeDesc();
    //String getSubTypeId();
    String getSubTypeDesc();
    BigDecimal getGrossAmount();
    BigDecimal getTotalDeduction();
    BigDecimal getNetAmount();
    String getBillDdocode();
    String getBillDdoName();
    String getBillHeadOfAccount();
    //String getBillGeneratedAt();
    String getPaidStatus();
    String getExecDeptCode();
    Long getExecDeptId();
    String getExecDeptName();
    //String getAggExecDdo();
    //String getAggExecDdoDesc();
    Long getSanctionDeptId();
    String getSanDeptCode();
    String getSanctionDeptDesc();

    String getSourceHead();
    String getSourceDdo();

    String getPao();
    String getPaoName();
    LocalDateTime getCreatedOn();

    String getFirstvendorId();
    String getFirstVendorName();
    String getVendorId();
    //String getVendorName();

    String getAggBillName();
    String getScheme();
    String getSubScheme();
    Long getBillSeqId();
    String getSapBillNo();
    String getContractorName();
    String getHoaDesc();
    Integer getBlmStatusId();
    String getBlmStatusDesc();
    Long getNoOfBills();
    String getSlab();
    Integer getSlabId();
    LocalDate getBillApprovedOn();

    String getPurpose();
}
