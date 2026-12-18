package com.example.workspace.ai.dashboard;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ReportDashBoardRepository extends JpaRepository<NidhiWmsDashboardPrBill,Long> {

    @Query(value="select distinct sanction_dept_id as id,san_dept_code as code,san_dept_desc as name\n" +
            "from works.nidhi_wms_dashboard_pr_bill \n" +
            "WHERE \n" +
            "      ((0 IN (:sanctIds) OR sanction_dept_id IN (:sanctIds))\n" +
            "   OR (0 IN (:execIds) OR executing_dept_id IN (:execIds)))\n" +
            "   AND ('0' IN (:ddoCodes) OR bill_ddocode IN (:ddoCodes))\n" +
            "ORDER BY 2",nativeQuery = true)
    List<DeptsDataProjection> getSanctDeptsData(@Param("sanctIds") List<Integer> sanDept,@Param("execIds") List<Integer> execDept, @Param("ddoCodes") List<String> ddoCodes);

    @Query(value="select distinct executing_dept_id as id,exec_dept_code as code,exec_dept_desc as name\n" +
            "from works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE \n" +
            "      ((0 IN (:sanctIds) OR sanction_dept_id IN (:sanctIds))\n" +
            "   OR (0 IN (:execIds) OR executing_dept_id IN (:execIds)))\n" +
            "   AND ('0' IN (:ddoCodes) OR bill_ddocode IN (:ddoCodes))\n" +
            "ORDER BY 2",nativeQuery = true)
    List<DeptsDataProjection> getExecDeptsData(@Param("sanctIds") List<Integer> sanDept,@Param("execIds") List<Integer> execDept, @Param("ddoCodes") List<String> ddoCodes);

    @Query(value = "SELECT DISTINCT scheme\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE \n" +
            "      ((0 IN (:sanctIds) OR sanction_dept_id IN (:sanctIds))\n" +
            "   OR (0 IN (:execIds) OR executing_dept_id IN (:execIds)))\n" +
            "   AND ('0' IN (:ddoCodes) OR bill_ddocode IN (:ddoCodes))\n" +
            "ORDER BY 1",nativeQuery = true)
    List<String> getSchemesData(@Param("sanctIds") List<Integer> sanDept, @Param("execIds") List<Integer> execDept, @Param("ddoCodes") List<String> ddoCodes);

    @Query(value="SELECT DISTINCT sub_scheme\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE \n" +
            "      ((0 IN (:sanctIds) OR sanction_dept_id IN (:sanctIds))\n" +
            "   OR (0 IN (:execIds) OR executing_dept_id IN (:execIds)))\n" +
            "   AND ('0' IN (:ddoCodes) OR bill_ddocode IN (:ddoCodes))\n" +
            "ORDER BY 1",nativeQuery = true)
    List<String> getFundingTypeData(@Param("sanctIds") List<Integer> sanDept, @Param("execIds") List<Integer> execDept, @Param("ddoCodes") List<String> ddoCodes);

    @Query(value="SELECT DISTINCT main_type as code,main_type_desc as name\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE \n" +
            "      ((0 IN (:sanctIds) OR sanction_dept_id IN (:sanctIds))\n" +
            "   OR (0 IN (:execIds) OR executing_dept_id IN (:execIds)))\n" +
            "   AND ('0' IN (:ddoCodes) OR bill_ddocode IN (:ddoCodes))\n" +
            "ORDER BY 2",nativeQuery = true)
    List<DeptsDataProjection> getBillTypeData(@Param("sanctIds") List<Integer> sanDept, @Param("execIds") List<Integer> execDept, @Param("ddoCodes") List<String> ddoCodes);

    @Query(value="Select distinct bill_ddocode as code,bill_ddo_name as name  FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE \n" +
            "      ((0 IN (:sanctIds) OR sanction_dept_id IN (:sanctIds))\n" +
            "   OR (0 IN (:execIds) OR executing_dept_id IN (:execIds)))\n" +
            "   AND ('0' IN (:ddoCodes) OR bill_ddocode IN (:ddoCodes))\n" +
            "ORDER BY 1",nativeQuery = true)
    List<DeptsDataProjection> getDdoData(@Param("sanctIds") List<Integer> sanDept, @Param("execIds") List<Integer> execDept, @Param("ddoCodes") List<String> ddoCodes);

    @Query(value="Select distinct bill_head_of_account FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE \n" +
            "      ((0 IN (:sanctIds) OR sanction_dept_id IN (:sanctIds))\n" +
            "   OR (0 IN (:execIds) OR executing_dept_id IN (:execIds)))\n" +
            "   AND ('0' IN (:ddoCodes) OR bill_ddocode IN (:ddoCodes))\n" +
            "ORDER BY 1",nativeQuery = true)
    List<String> getHoaList(@Param("sanctIds") List<Integer> sanDept, @Param("execIds") List<Integer> execDept, @Param("ddoCodes") List<String> ddoCodes);

    @Query(value="select lastupdated_on from works.nidhi_wms_dashboard_pr_bill limit 1",nativeQuery = true)
    LocalDateTime getLastUpdatedOn();

    @Query(value = "select state_hod as stateHod,dept_id as sanDeptIds,exe_dept_id as execDeptIds \n" +
            "from works.wms_dashboard_state_hod where position_id = :positionId and status is true",nativeQuery = true)
    DeptsDashBoard getStateHodData(@Param("positionId") Long positionId);

    @Query(value="select count(*) from masters.org_unit_mst where org_id= :orgId and org_unit_level=1",nativeQuery = true)
    Long getOrgUnitDetails(@Param("orgId") Long orgId);

    @Query(value="select distinct ddocode from masters.org_unit_ddocode_map where org_id= :orgId",nativeQuery = true)
    List<String> getOrgIdDdo(@Param("orgId") Long orgId);

    @Query(value = "select\n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED';",nativeQuery = true)
    BillsDataProjection getDashBoardData(@Param("sanDept") List<Integer> sanDept, @Param("execDept") List<Integer> execDept, @Param("schemes") List<String> schemes, @Param("fundType") List<String> fundType, @Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "sanction_dept_id as deptId,san_dept_code as deptCode, san_dept_desc as deptName,\n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "group by 1,2,3 order by san_dept_code",nativeQuery = true)
    List<BillsDataProjection> getSanctionBillsData(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "executing_dept_id as deptId,exec_dept_code as deptCode, exec_dept_desc as deptName,\n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "group by 1,2,3 order by exec_dept_code",nativeQuery = true)
    List<BillsDataProjection> getExecBillsData(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "scheme as scheme,\n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "group by 1 order by scheme",nativeQuery = true)
    List<BillsDataProjection> getSchemeBillsData(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "sub_scheme as fundingType,\n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "group by 1 order by sub_scheme",nativeQuery = true)
    List<BillsDataProjection> getFundTypeBillsData(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "main_type as billType ,main_type_desc as billTypeDesc,\n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "group by 1,2 order by 2",nativeQuery = true)
    List<BillsDataProjection> getBillTypeBillsData(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "bill_ddocode as ddoCode,bill_ddo_name as ddoName,exec_dept_code as deptCode, exec_dept_desc as deptName,executing_dept_id as deptId, \n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))\n" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "group by 1,2,3,4,5 order by 3,1",nativeQuery = true)
    List<BillsDataProjection> getDDOBillsData(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "bill_head_of_account as headOfAccount,hoa_desc as hoaDesc,sanction_dept_id as deptId,san_dept_code as deptCode, san_dept_desc as deptName,\n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "ROUND(SUM(gross_amount) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "ROUND(SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM works.nidhi_wms_dashboard_pr_bill\n" +
            "WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate \n" +
            "AND (:applyAggDate = FALSE OR (cast(agg_start_date as date)>=:aggFromDate AND cast(agg_start_date as date)<=:aggToDate))\n"+
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "and ('0' in (:schemes) or scheme in (:schemes))\n" +
            "and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "AND COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "group by 1,2,3,4,5 order by 4,1",nativeQuery = true)
    List<BillsDataProjection> getHoaBillsData(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "b.hoa as headOfAccount,b.deptcode as deptCode,\n" +
            "(case when b.scheme is null then 'Others' else b.scheme end) as scheme,\n" +
            "ROUND((coalesce(b.totalBudgetvalue,0)) / 10000000.0, 2) as totalBudgetvalue,\n" +
            "ROUND((coalesce(mb.unbilled_mbook_amount,0)) / 10000000.0, 2) AS unBilledMBookValue,\n" +
            "coalesce(totalBills,0) AS totalBills,\n" +
            "ROUND((coalesce(totalBillsvalue,0)) / 10000000.0, 2) AS totalBillsvalue,\n" +
            "coalesce(inProcessBills,0) AS inProcessBills,\n" +
            "ROUND((coalesce(inProcessValue,0)) / 10000000.0, 2) AS inProcessValue,\n" +
            "coalesce(approvedBills,0) AS approvedBills,\n" +
            "ROUND((coalesce(approvedBillsvalue,0)) / 10000000.0, 2) AS approvedBillsvalue,\n" +
            "coalesce(paidbills,0)AS paidbills,\n" +
            "ROUND((coalesce(paidBillsValue,0)) / 10000000.0, 2) AS paidBillsValue,\n" +
            "coalesce(unPaidBills,0) AS unPaidBills,\n" +
            "ROUND((coalesce(unPaidBillsValue,0)) / 10000000.0, 2) AS unPaidBillsValue\n" +
            "FROM\n" +
            "(select a.hoa,b.deptcode,b.dept_id,\n" +
            "(case when a.deptcode ilike '%ICD%' and minor_head not in ('001','101')\n" +
            "then minor_head_desc else sub_head_desc end) as scheme,grpsub_head_desc as funding_pattern,\n" +
            "coalesce(c.budget_amount,0) AS totalBudgetvalue\n" +
            "from masters.zgoap_hoa a join masters.dept_mst b on a.deptcode=b.deptcode\n" +
            "join (\n" +
            "select hoa,sum(available_for_expenditure) as budget_amount\n" +
            "from works.hoa_ddo_budget \n" +
            "where ('0' in (:hoaCodes) or hoa  in (:hoaCodes))\n" +
            "group by 1\n" +
            ") c on c.hoa=a.hoa\n" +
            "where a.year='2025' \n" +
            "and ( 0 in (:sanDept) or b.dept_id in (:sanDept))\n" +
            "and ('0' in (:hoaCodes) or a.hoa  in (:hoaCodes))\n" +
            ")b\n" +
            "left join\n" +
            "(\n" +
            "select headOfAccount, \n" +
            "COUNT(distinct bill_no) AS totalBills,\n" +
            "SUM(gross_amount) AS totalBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN 1 else 0 END) AS inProcessBills,\n" +
            "SUM(CASE WHEN bill_status IN ('S01', 'S02') THEN gross_amount ELSE 0 END) AS inProcessValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN 1 else 0  END) AS approvedBills,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') THEN gross_amount ELSE 0 END)  AS approvedBillsvalue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and paid_status='Paid' THEN 1 else 0  END) AS paidbills,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Paid' THEN gross_amount ELSE 0 END) AS paidBillsValue,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN 1 else 0  END) AS unPaidBills,\n" +
            "SUM(CASE WHEN bill_status IN ('S03') and  paid_status='Approved Not paid' THEN gross_amount ELSE 0 END) AS unPaidBillsValue\n" +
            "from (\n" +
            "select \n" +
            "(case when source_head='' or source_head is null then bill_head_of_account else source_head end) as headOfAccount,\n" +
            "bill_no,gross_amount,bill_status,paid_status \n" +
            "from\n" +
            "works.nidhi_wms_dashboard_pr_bill \n" +
            "where cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate\n" +
            "--AND (:applyAggDate = FALSE OR (agg_start_date as date>=:aggFromDate AND agg_start_date as date<=:aggToDate))\n" +
            "--and (0 in (:sanDept) or sanction_dept_id in (:sanDept))\n" +
            "--and (0 in (:execDept) or executing_dept_id  in (:execDept))\n" +
            "--and ('0' in (:schemes) or scheme in (:schemes))\n" +
            "--and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "--and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "--and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "and COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "and sub_scheme<>'Bank Based'\n" +
            ")x1\n" +
            "where ('0' in (:hoaCodes)  or ( headOfAccount in (:hoaCodes) ) )\n" +
            "group by 1\n" +
            ")a on (b.hoa=a.headOfAccount)\n" +
            "left join (\n" +
            "select ts_head_of_account,\n" +
            "SUM(coalesce(unbilled_mbook_amount,0)) as unbilled_mbook_amount\n" +
            "from works.nidhi_dashboard_hoa_ddo_mbook_unbilled_amount\n" +
            "where ('0' in (:hoaCodes) or ts_head_of_account  in (:hoaCodes))\n" +
            "group by 1\n" +
            ")mb on (b.hoa=mb.ts_head_of_account)\n" +
            "where ('0' in (:hoaCodes) or b.hoa  in (:hoaCodes))",nativeQuery = true)
    List<BillsDataProjection> getBudgetVsExpenditure(@Param("sanDept") List<Integer> sanDept,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to);

    @Query(value="WITH slab_data AS (\n" +
            "    SELECT\n" +
            "      CASE\n" +
            "            WHEN gross_amount < 500000 THEN '0 - <5 Lakhs'\n" +
            "            WHEN gross_amount >= 500000 AND gross_amount < 1000000 THEN '5 - <10 Lakhs'\n" +
            "            WHEN gross_amount >= 1000000 AND gross_amount < 2000000 THEN '10 - <20 Lakhs'\n" +
            "            WHEN gross_amount >= 2000000 AND gross_amount < 5000000 THEN '20 - <50 Lakhs'\n" +
            "            WHEN gross_amount >= 5000000 AND gross_amount < 10000000 THEN '50 Lakhs - <1 Crore'\n" +
            "            WHEN gross_amount >= 10000000 AND gross_amount < 50000000 THEN '1 Crore - <5 Crores'\n" +
            "            WHEN gross_amount >= 50000000 AND gross_amount < 100000000 THEN '5 Crores - <10 Crores'\n" +
            "            WHEN gross_amount >= 100000000 AND gross_amount < 200000000 THEN '10 Crores - <20 Crores'\n" +
            "            WHEN gross_amount >= 200000000 AND gross_amount < 500000000 THEN '20 Crores - <50 Crores'\n" +
            "            ELSE '>=50 Crores'\n" +
            "        END AS slab,\n" +
            "         case\n" +
            "            WHEN gross_amount <  500000 THEN '1'\n" +
            "            WHEN gross_amount >= 500000 AND gross_amount    < 1000000 THEN '2'\n" +
            "            WHEN gross_amount >= 1000000 AND gross_amount   < 2000000 THEN '3'\n" +
            "            WHEN gross_amount >= 2000000 AND gross_amount   < 5000000 THEN '4'\n" +
            "            WHEN gross_amount >= 5000000 AND gross_amount   < 10000000 THEN '5'\n" +
            "            WHEN gross_amount >= 10000000 AND gross_amount  < 50000000 THEN '6'\n" +
            "            WHEN gross_amount >= 50000000 AND gross_amount  < 100000000 THEN '7'\n" +
            "            WHEN gross_amount >= 100000000 AND gross_amount < 200000000 THEN '8'\n" +
            "            WHEN gross_amount >= 200000000 AND gross_amount < 500000000 THEN '9'\n" +
            "            ELSE '10'\n" +
            "        END AS slab_id,\n" +
            "        COUNT(*) AS no_of_bills,\n" +
            "        ROUND(SUM(gross_amount) / 10000000.0, 2) AS gross_amount\n" +
            "    FROM works.nidhi_wms_dashboard_pr_bill \n" +
            "    where \n" +
            "    paid_status='Approved Not paid' and bill_status IN ('S03')\n" +
            "    and (:applyAggDate = FALSE OR (agg_start_date is not null and agg_start_date >= :aggFromDate and agg_start_date <= :aggToDate))\n" +
            "    and cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate\n" +
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "    and ('0' in (:schemes) or scheme in (:schemes))\n" +
            "    and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "    and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "    and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "    and ('0' in (:hoaCodes) or bill_head_of_account  in (:hoaCodes))\n" +
            "    and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "    GROUP BY 1,2\n" +
            ")\n" +
            "SELECT\n" +
            "    cast(slab_id as int2) as slabId,\n" +
            "    slab as slab,\n" +
            "    no_of_bills as noOfBills,\n" +
            "    gross_amount as grossAmount,\n" +
            "    SUM(no_of_bills) OVER (ORDER BY cast(slab_id as int2)) AS  cumulativeBills,\n" +
            "    SUM(gross_amount) OVER (ORDER BY cast(slab_id as int2)) AS cumulativeGrossAmount\n" +
            "FROM slab_data order by 1",nativeQuery = true)
    List<BillsDataProjection> getAmountWiseSlabReport(@Param("sanDept") List<Integer> sanDept,@Param("execDept") List<Integer> execDept,@Param("schemes") List<String> schemes,@Param("fundType") List<String> fundType,@Param("ddoCodes") List<String> ddoCodes,@Param("hoaCodes") List<String> hoaCodes,@Param("fromDate")LocalDate from,@Param("toDate")LocalDate to,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor,@Param("billTypes") List<String> billTypes);

    @Query(value="select\n" +
            "    main_type,case when bill_generated_at='NIDHI' then bill_no else '-' end as billNo,\n" +
            "    bill_seq_id as billSeqId, sap_bill_num as sapBillNo, bill_generated_at as billGeneratedAt,\n" +
            "    bill_ddocode as billDdocode, bill_ddo_name as billDdoName,contractor_id AS vendorId, contractor_name as contractorName,\n" +
            "    ROUND(gross_amount / 100000.0, 2) as grossAmount,\n" +
            "    ROUND(total_deduction / 100000.0, 2) as totalDeduction,\n" +
            "    ROUND(net_amount / 100000.0, 2) as netAmount,\n" +
            "    bill_head_of_account as billHeadOfAccount, hoa_Desc as hoaDesc,source_head as sourceHead, scheme as scheme,\n" +
            "    bill_status as billStatus, bill_status_desc as billStatusDesc,aggrementname_billname AS aggBillName,bill_approved_on as billApprovedOn,\n" +
            "    case when paid_status='Approved Not paid' then 'WFC' \n" +
            "         when paid_status = '' then '-' \n" +
            "         else paid_status \n" +
            "    end as paidStatus,a.blm_status_id as blmStatusId,coalesce(b.status,'-') as blmStatusDesc,\n" +
            "    CASE\n" +
            "            WHEN gross_amount < 500000 THEN '0 - <5 Lakhs'\n" +
            "            WHEN gross_amount >= 500000 AND gross_amount < 1000000 THEN '5 - <10 Lakhs'\n" +
            "            WHEN gross_amount >= 1000000 AND gross_amount < 2000000 THEN '10 - <20 Lakhs'\n" +
            "            WHEN gross_amount >= 2000000 AND gross_amount < 5000000 THEN '20 - <50 Lakhs'\n" +
            "            WHEN gross_amount >= 5000000 AND gross_amount < 10000000 THEN '50 Lakhs - <1 Crore'\n" +
            "            WHEN gross_amount >= 10000000 AND gross_amount < 50000000 THEN '1 Crore - <5 Crores'\n" +
            "            WHEN gross_amount >= 50000000 AND gross_amount < 100000000 THEN '5 Crores - <10 Crores'\n" +
            "            WHEN gross_amount >= 100000000 AND gross_amount < 200000000 THEN '10 Crores - <20 Crores'\n" +
            "            WHEN gross_amount >= 200000000 AND gross_amount < 500000000 THEN '20 Crores - <50 Crores'\n" +
            "            ELSE '>=50 Crores'\n" +
            "        END AS slab,\n" +
            "         case\n" +
            "            WHEN gross_amount <  500000 THEN '1'\n" +
            "            WHEN gross_amount >= 500000 AND gross_amount    < 1000000 THEN '2'\n" +
            "            WHEN gross_amount >= 1000000 AND gross_amount   < 2000000 THEN '3'\n" +
            "            WHEN gross_amount >= 2000000 AND gross_amount   < 5000000 THEN '4'\n" +
            "            WHEN gross_amount >= 5000000 AND gross_amount   < 10000000 THEN '5'\n" +
            "            WHEN gross_amount >= 10000000 AND gross_amount  < 50000000 THEN '6'\n" +
            "            WHEN gross_amount >= 50000000 AND gross_amount  < 100000000 THEN '7'\n" +
            "            WHEN gross_amount >= 100000000 AND gross_amount < 200000000 THEN '8'\n" +
            "            WHEN gross_amount >= 200000000 AND gross_amount < 500000000 THEN '9'\n" +
            "            ELSE '10'\n" +
            "        END AS slabId\n" +
            "   from works.nidhi_wms_dashboard_pr_bill a \n" +
            "   left join works.blm_status_mst b on a.blm_status_id=b.status_id\n" +
            "  WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate\n" +
            "    and (:applyAggDate = FALSE OR (agg_start_date >=:aggFromDate AND agg_start_date<=:aggToDate))\n" +
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "    and ('0' in (:schemes) or scheme in (:schemes))\n" +
            "    and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "    and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "    and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "    and ('0' in (:hoa) or bill_head_of_account in (:hoa))\n" +
            "    and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "    and COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "    and ('0' in (:billStatus) or bill_status in (:billStatus))\n" +
            "    and ('0' in (:paidStatus) or paid_status  in (:paidStatus)) order by 2",nativeQuery = true)
    List<BillReport> getBillsTableData(@Param("sanDept") List<Integer> sanDept, @Param("execDept") List<Integer> execDept, @Param("schemes") List<String> schemes, @Param("fundType") List<String> fundType, @Param("ddoCodes") List<String> ddoCodes, @Param("fromDate")LocalDate from, @Param("toDate")LocalDate to, @Param("billStatus") List<String> billStatus, @Param("paidStatus") List<String> paidStatus,@Param("billTypes") List<String> billTypes,@Param("hoa") List<String> hoa,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor);

    @Query(value="select blm_status_id as blmStatusId,blm_status_desc as blmStatusDesc,\n" +
            "count(*) as noOfBills, \n" +
            "sum(grossAmount) as grossAmount\n" +
            "from (\n" +
            "select\n" +
            "    main_type,case when bill_generated_at='NIDHI' then bill_no else '-' end as billNo,\n" +
            "    bill_seq_id as billSeqId, sap_bill_num as sapBillNo, bill_generated_at as billGeneratedAt,\n" +
            "    bill_ddocode as billDdocode, bill_ddo_name as billDdoName, contractor_name as contractorName,\n" +
            "    ROUND(gross_amount / 100000.0, 2) as grossAmount,\n" +
            "    ROUND(total_deduction / 100000.0, 2) as totalDeduction,\n" +
            "    ROUND(net_amount / 100000.0, 2) as netAmount,\n" +
            "    bill_head_of_account as billHeadOfAccount, hoa_Desc as hoaDesc, scheme as scheme,\n" +
            "    bill_status as billStatus, bill_status_desc as billStatusDesc,\n" +
            "    case when paid_status='Approved Not paid' then 'WFC'\n" +
            "         when paid_status = '' then '-'\n" +
            "         else paid_status\n" +
            "    end as paidStatus,a.blm_status_id,coalesce(b.status,'-') as blm_status_desc\n" +
            "   from works.nidhi_wms_dashboard_pr_bill a \n" +
            "   left join works.blm_status_mst b on a.blm_status_id=b.status_id\n" +
            "  WHERE cast(created_on as date)>=:fromDate AND cast(created_on as date)<=:toDate\n" +
            "    and (:applyAggDate = FALSE OR (agg_start_date >=:aggFromDate AND agg_start_date<=:aggToDate))\n" +
            "AND (\n" +
            "    (:applyFilters IS FALSE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             OR (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "    ))\n" +
            "    OR\n" +
            "    (\n" +
            "        :applyFilters IS TRUE\n" +
            "        AND (\n" +
            "                (0 IN (:sanDept) OR sanction_dept_id IN (:sanDept))\n" +
            "             AND (0 IN (:execDept) OR executing_dept_id IN (:execDept))\n" +
            "            )\n" +
            "    )\n" +
            ")\n" +
            "    and ('0' in (:schemes) or scheme in (:schemes))\n" +
            "    and ('0' in (:fundType) or sub_scheme in (:fundType))\n" +
            "    and ('0' in (:ddoCodes) or bill_ddocode  in (:ddoCodes))\n" +
            "    and ('0' in (:billTypes) or main_type  in (:billTypes))\n" +
            "    and ('0' in (:hoa) or bill_head_of_account in (:hoa))\n" +
            "    and (:vendor = '0' or contractor_id LIKE '%' || :vendor || '%')\n"+
            "    and COALESCE(paid_status, '') <> 'CLOSED'\n" +
            "    and ('0' in (:billStatus) or bill_status in (:billStatus))\n" +
            "    and ('0' in (:paidStatus) or paid_status  in (:paidStatus)) \n" +
            ")x \n" +
            "group by 1,2\n" +
            "order by 1",nativeQuery = true)
    List<InProcessBillsProjection> getInProcessBillsTableData(@Param("sanDept") List<Integer> sanDept, @Param("execDept") List<Integer> execDept, @Param("schemes") List<String> schemes, @Param("fundType") List<String> fundType, @Param("ddoCodes") List<String> ddoCodes, @Param("fromDate")LocalDate from, @Param("toDate")LocalDate to, @Param("billStatus") List<String> billStatus, @Param("paidStatus") List<String> paidStatus,@Param("billTypes") List<String> billTypes,@Param("hoa") List<String> hoa,@Param("applyFilters") Boolean applyFilters,@Param("applyAggDate") Boolean applyAggDate,@Param("aggFromDate")LocalDate aggFrom,@Param("aggToDate")LocalDate aggTo,@Param("vendor") String Vendor);

}
