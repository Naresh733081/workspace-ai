package com.example.workspace.ai.dashboard;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "nidhi_wms_dashboard_pr_bill",
        schema = "works"
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NidhiWmsDashboardPrBill {

    @Id
    @Column(name = "bill_seq_id")
    private Long billSeqId;

    @Column(name = "as_no")
    private Long asNo;

    @Column(name = "tech_san_no")
    private String techSanNo;

    @Column(name = "agg_no")
    private Long aggNo;

    @Column(name = "mbook_id")
    private Long mbookId;

    @Column(name = "bill_no", length = 50)
    private String billNo;

    @Column(name = "bill_status", length = 100)
    private String billStatus;

    @Column(name = "bill_status_desc", length = 50)
    private String billStatusDesc;

    @Column(name = "main_type")
    private String mainType;

    @Column(name = "main_type_desc", length = 300)
    private String mainTypeDesc;

    @Column(name = "sub_type_id")
    private String subTypeId;

    @Column(name = "sub_type_desc", length = 300)
    private String subTypeDesc;

    @Column(name = "gross_amount", precision = 18, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "total_deduction", precision = 18, scale = 2)
    private BigDecimal totalDeduction;

    @Column(name = "net_amount", precision = 18, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "bill_ddocode", length = 11)
    private String billDdocode;

    @Column(name = "bill_ddo_name", length = 500)
    private String billDdoName;

    @Column(name = "bill_head_of_account", length = 21)
    private String billHeadOfAccount;

    @Column(name = "bill_generated_at")
    private String billGeneratedAt;

    @Column(name = "paid_status")
    private String paidStatus;

    @Column(name = "exec_dept_code", length = 20)
    private String execDeptCode;

    @Column(name = "exec_dept_desc")
    private String execDeptDesc;

    @Column(name = "executing_dept_id")
    private Integer executingDeptId;

    @Column(name = "agg_exec_ddo")
    private String aggExecDdo;

    @Column(name = "agg_exec_ddo_desc")
    private String aggExecDdoDesc;

    @Column(name = "pao")
    private String pao;

    @Column(name = "pao_name")
    private String paoName;

    @Column(name = "sanction_dept_id")
    private Integer sanctionDeptId;

    @Column(name = "san_dept_desc")
    private String sanDeptDesc;

    @Column(name = "created_on")
    private LocalDateTime createdOn;

    @Column(name = "lastupdated_on")
    private LocalDateTime lastupdatedOn;

    @Column(name = "source_head")
    private String sourceHead;

    @Column(name = "san_dept_code")
    private String sanDeptCode;

    @Column(name = "scheme")
    private String scheme;

    @Column(name = "sub_scheme")
    private String subScheme;

    @Column(name = "blm_status_id")
    private Integer blmStatusId;

    @Column(name = "cfms_payment_status", length = 100)
    private String cfmsPaymentStatus;

    @Column(name = "sap_bill_num", length = 20)
    private String sapBillNum;

    @Column(name = "contractor_id")
    private String contractorId;

    @Column(name = "contractor_name")
    private String contractorName;

    @Column(name = "aggrementname_billname")
    private String aggrementnameBillname;

    @Column(name = "hoa_desc")
    private String hoaDesc;

    @Column(name = "agreement_value")
    private BigDecimal agreementValue;

    @Column(name = "ts_amount")
    private BigDecimal tsAmount;

    @Column(name = "agg_start_date")
    private LocalDate aggStartDate;

    @Column(name = "bill_approved_on")
    private LocalDate billApprovedOn;

    @Column(name = "payment_date")
    private LocalDateTime paymentDate;

    @Column(name = "blm_status_desc", length = 100)
    private String blmStatusDesc;

    @Column(name = "as_name")
    private String asName;

    @Column(name = "ts_workname")
    private String tsWorkname;

    @Column(name = "dist_name")
    private String distName;

    @Column(name = "source_ddo", length = 50)
    private String sourceDdo;

    @Column(name = "as_amount", precision = 18, scale = 2)
    private BigDecimal asAmount;

    @Column(name = "source_hoa_desc")
    private String sourceHoaDesc;

    @Column(name = "utr")
    private String utr;

    @Column(name = "reason")
    private String reason;

    @Column(name = "work_type", length = 50)
    private String workType;
}

