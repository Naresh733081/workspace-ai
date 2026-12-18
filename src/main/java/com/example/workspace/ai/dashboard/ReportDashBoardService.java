package com.example.workspace.ai.dashboard;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReportDashBoardService {

    @Autowired
    private ReportDashBoardRepository repo;


    public DeptListDTO getDeptsList(HttpServletRequest request) {

        List<Integer> sanDepts = new ArrayList<>();
        List<Integer> execDepts = new ArrayList<>();
        List<String> ddos = new ArrayList<>();

        sanDepts.add(0);
        execDepts.add(0);
        ddos.add("0");
        DeptListDTO dto = new DeptListDTO();
        dto.setSanction(sanDepts);
        dto.setExec(execDepts);
        dto.setDdo(ddos);

        return dto;
    }

    public void updateApplyAggDate(FiltersDTO filters) {

        LocalDate defaultAggFrom = LocalDate.of(2000, 4, 1);
        LocalDate defaultAggTo = LocalDate.now();

        boolean isDefaultRange = defaultAggFrom.equals(filters.getAggFromDate()) && defaultAggTo.equals(filters.getAggToDate());

        filters.setApplyAggDate(!isDefaultRange);
    }


    public List<DeptsDataProjection> getSanctDeptsData(HttpServletRequest request) {
        DeptListDTO dto = getDeptsList(request);
        return repo.getSanctDeptsData(dto.getSanction(), dto.getExec(), dto.getDdo());
    }

    public List<DeptsDataProjection> getExecDeptsData(HttpServletRequest request) {
        DeptListDTO dto = getDeptsList(request);
        return repo.getExecDeptsData(dto.getSanction(), dto.getExec(), dto.getDdo());
    }

    public List<String> getSchemesData(HttpServletRequest request) {
        DeptListDTO dto = getDeptsList(request);
        return repo.getSchemesData(dto.getSanction(), dto.getExec(), dto.getDdo());
    }

    public List<String> getFundingTypeData(HttpServletRequest request) {
        DeptListDTO dto = getDeptsList(request);
        return repo.getFundingTypeData(dto.getSanction(), dto.getExec(), dto.getDdo());
    }

    public List<DeptsDataProjection> getDdoData(HttpServletRequest request) {
        DeptListDTO dto = getDeptsList(request);
        return repo.getDdoData(dto.getSanction(), dto.getExec(), dto.getDdo());
    }

    public List<String> getHoaList(HttpServletRequest request) {
        DeptListDTO dto = getDeptsList(request);
        return repo.getHoaList(dto.getSanction(), dto.getExec(), dto.getDdo());
    }

    public Map<String, List<Object>> getAllFilters(HttpServletRequest request) {
        DeptListDTO dto = getDeptsList(request);
        List<Integer> sanction = dto.getSanction();
        List<Integer> exec = dto.getExec();
        List<String> ddo = dto.getDdo();

        Map<String, List<Object>> result = new HashMap<>();
        result.put("sanctDepts", new ArrayList<>(repo.getSanctDeptsData(sanction, exec, ddo)));
        result.put("execDepts", new ArrayList<>(repo.getExecDeptsData(sanction, exec, ddo)));
        result.put("schemes", new ArrayList<>(repo.getSchemesData(sanction, exec, ddo)));
        result.put("fundTypes", new ArrayList<>(repo.getFundingTypeData(sanction, exec, ddo)));
        result.put("billTypes", new ArrayList<>(repo.getBillTypeData(sanction, exec, ddo)));
        result.put("ddos", new ArrayList<>(repo.getDdoData(sanction, exec, ddo)));
        result.put("hoas", new ArrayList<>(repo.getHoaList(sanction, exec, ddo)));
        result.put("lastUpdatedOn", Collections.singletonList(repo.getLastUpdatedOn()));

        return result;
    }

    public Map<String, List<BillsDataProjection>> getAllBillsData(FiltersDTO filters, HttpServletRequest request) {

        updateApplyAggDate(filters);
        validateVendorCode(filters);

        normalizeDeptAndDdoFilters(filters, request);

        Boolean applyFilters = filters.getApplyFilters();
        List<Integer> sanDept = filters.getSanctionDept();
        List<Integer> execDept = filters.getExecutionDept();
        List<String> ddo = filters.getDdo();
        List<String> scheme = filters.getScheme();
        List<String> fundType = filters.getFundType();
        List<String> billType = filters.getBillType();
        List<String> hoa = filters.getHoa();

        Map<String, List<BillsDataProjection>> data = new HashMap<>();

        try {
            Map<String, LocalDate> dateMap = resolveDates(filters);

            LocalDate from = dateMap.get("from");
            LocalDate to = dateMap.get("to");

            data.put("sanDept", repo.getSanctionBillsData(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            data.put("execDept", repo.getExecBillsData(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            data.put("schemes", repo.getSchemeBillsData(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            data.put("fundType", repo.getFundTypeBillsData(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            data.put("billType", repo.getBillTypeBillsData(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            data.put("ddoData", repo.getDDOBillsData(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            data.put("hoaData", repo.getHoaBillsData(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            data.put("budgetExpenditure", repo.getBudgetVsExpenditure(sanDept, hoa, from, to));
            data.put("amountSlabReport", repo.getAmountWiseSlabReport(sanDept, execDept, scheme, fundType, ddo, hoa, from, to, applyFilters, filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), billType));
            return data;

        } catch (DateTimeParseException e) {
            throw new RuntimeException("Invalid date format, expected yyyy-MM-dd: " + e.getMessage());
        } catch (Exception e) {
            throw new RuntimeException("Error processing bills data: " + e.getMessage());
        }
    }

    public BillsDataProjection getDashBoardData(FiltersDTO filters, HttpServletRequest request) {

        List<String> scheme = filters.getScheme();
        List<String> fundType = filters.getFundType();
        List<String> hoa = filters.getHoa();

        updateApplyAggDate(filters);
        validateVendorCode(filters);

        normalizeDeptAndDdoFilters(filters, request);

        try {
            Map<String, LocalDate> dateMap = resolveDates(filters);

            LocalDate from = dateMap.get("from");
            LocalDate to = dateMap.get("to");

            return repo.getDashBoardData(filters.getSanctionDept(), filters.getExecutionDept(), scheme, fundType, filters.getDdo(), hoa, from, to, filters.getApplyFilters(), filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode(), filters.getBillType());

        } catch (Exception e) {
            throw new RuntimeException("Error parsing or processing dates: " + e.getMessage());
        }
    }

    public List<BillReport> getBillsTableData(FiltersDTO filters, HttpServletRequest request) {

        updateApplyAggDate(filters);
        validateVendorCode(filters);

        normalizeDeptAndDdoFilters(filters, request);

        Map<String, List<String>> statusMap = resolveStatus(filters.getStatus());

        List<String> billStatus = statusMap.get("billStatus");
        List<String> paidStatus = statusMap.get("paidStatus");

        Map<String, LocalDate> dateMap = resolveDates(filters);

        LocalDate from = dateMap.get("from");
        LocalDate to = dateMap.get("to");

        return repo.getBillsTableData(filters.getSanctionDept(), filters.getExecutionDept(), filters.getScheme(), filters.getFundType(), filters.getDdo(), from, to, billStatus, paidStatus, filters.getBillType(), filters.getHoa(), filters.getApplyFilters(), filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode());
    }


    public List<InProcessBillsProjection> getInProcessBillsTableData(FiltersDTO filters, HttpServletRequest request) {

        updateApplyAggDate(filters);
        validateVendorCode(filters);

        normalizeDeptAndDdoFilters(filters, request);

        Map<String, List<String>> statusMap = resolveStatus(filters.getStatus());

        List<String> paidStatus = statusMap.get("paidStatus");
        List<String> billStatus = statusMap.get("billStatus");

        Map<String, LocalDate> dateMap = resolveDates(filters);

        LocalDate from = dateMap.get("from");
        LocalDate to = dateMap.get("to");

        return repo.getInProcessBillsTableData(filters.getSanctionDept(), filters.getExecutionDept(), filters.getScheme(), filters.getFundType(), filters.getDdo(), from, to, billStatus, paidStatus, filters.getBillType(), filters.getHoa(), filters.getApplyFilters(), filters.getApplyAggDate(), filters.getAggFromDate(), filters.getAggToDate(), filters.getVendorCode());
    }

//    private List<Integer> resolveSanctionDept(FiltersDTO filters, HttpServletRequest request) {
//        if (filters.getSanctionDept().contains(0)) {
//            return new ArrayList<>(getDeptsList(request));
//        }
//        return filters.getSanctionDept();
//    }

    private void normalizeDeptAndDdoFilters(FiltersDTO filters, HttpServletRequest request) {
        List<Integer> sanDept = filters.getSanctionDept();
        List<Integer> execDept = filters.getExecutionDept();
        List<String> ddo = filters.getDdo();

        // default applyFilters
        if (filters.getApplyFilters() == null || (sanDept.contains(0) && execDept.contains(0))) {
            filters.setApplyFilters(false);
        }

        DeptListDTO result = getDeptsList(request);

        // sanction selected, execution = ALL
        if (!sanDept.contains(0) && sanDept.size() == 1 && execDept.contains(0)) {
            if (!result.getSanction().contains(sanDept.get(0))) {
                filters.setExecutionDept(new ArrayList<>(result.getExec()));
            }
        }

        // execution selected, sanction = ALL
        if (!execDept.contains(0) && execDept.size() == 1 && sanDept.contains(0)) {
            if (!result.getExec().contains(execDept.get(0))) {
                filters.setSanctionDept(new ArrayList<>(result.getSanction()));
            }
        }

        // both ALL
        if (filters.getSanctionDept().contains(0) && filters.getExecutionDept().contains(0)) {
            filters.setSanctionDept(new ArrayList<>(result.getSanction()));
            filters.setExecutionDept(new ArrayList<>(result.getExec()));
        }

        // DDO ALL
        if (ddo.contains("0")) {
            filters.setDdo(new ArrayList<>(result.getDdo()));
        }
    }

    private void validateVendorCode(FiltersDTO filters) {
        if (filters.getVendorCode() == null || !filters.getVendorCode().matches("\\d{10}")) {
            filters.setVendorCode("0");
        }
    }

    private Map<String, List<String>> resolveStatus(String status) {

        List<String> billStatus;
        List<String> paidStatus;

        switch (status) {
            case "GENERATED":
                billStatus = new ArrayList<>(Arrays.asList("S01", "S02", "S03"));
                paidStatus = Collections.singletonList("0");
                break;

            case "INPROCESS":
                billStatus = new ArrayList<>(Arrays.asList("S01", "S02"));
                paidStatus = Collections.singletonList("0");
                break;

            case "APPROVED":
                billStatus = Collections.singletonList("S03");
                paidStatus = Collections.singletonList("0");
                break;

            case "PAID":
                billStatus = Collections.singletonList("0");
                paidStatus = Collections.singletonList("Paid");
                break;

            case "UNPAID":
                billStatus = Collections.singletonList("0");
                paidStatus = Collections.singletonList("Approved Not paid");
                break;

            default:
                billStatus = new ArrayList<>();
                paidStatus = new ArrayList<>();
        }

        Map<String, List<String>> map = new HashMap<>();
        map.put("billStatus", billStatus);
        map.put("paidStatus", paidStatus);

        return map;
    }

    private Map<String, LocalDate> resolveDates(FiltersDTO filters) {

        LocalDate from;
        LocalDate to;

        // Case 1: Normal valid dates
        if (filters.getFromDate() != null && filters.getToDate() != null
                && !filters.getFromDate().isEmpty()
                && !filters.getToDate().isEmpty()) {

            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
            from = LocalDate.parse(filters.getFromDate(), formatter);
            to = LocalDate.parse(filters.getToDate(), formatter);
        }
        // Case 2: Invalid input
        else {
            throw new RuntimeException("Invalid dates: both fromDate and toDate must be provided");
        }

        Map<String, LocalDate> map = new HashMap<>();
        map.put("from", from);
        map.put("to", to);

        return map;
    }


}
