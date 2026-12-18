package com.example.workspace.ai.dashboard;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class ReportDashBoardController {
    @Autowired
    private ReportDashBoardService DashBoardService;

    @GetMapping("/getSanctDeptsData")
    public List<DeptsDataProjection> getSanctDeptsData(HttpServletRequest request) {
        return DashBoardService.getSanctDeptsData(request);
    }

    @GetMapping("/getExecDeptsData")
    public List<DeptsDataProjection> getExecDeptsData(HttpServletRequest request) {
        return DashBoardService.getExecDeptsData(request);
    }

    @GetMapping("/getSchemesData")
    public List<String> getSchemesData(HttpServletRequest request) {
        return DashBoardService.getSchemesData(request);
    }

    @GetMapping("/getFundingTypeData")
    public List<String> getFundingTypeData(HttpServletRequest request) {
        return DashBoardService.getFundingTypeData(request);
    }

    @GetMapping("/getDdoData")
    public List<DeptsDataProjection> getDdoData(HttpServletRequest request) {
        return DashBoardService.getDdoData(request);
    }

    @GetMapping("/getHoaList")
    public List<String> getHoaList(HttpServletRequest request) {
        return DashBoardService.getHoaList(request);
    }

    @GetMapping("/filters/all")
    public Map<String,List<Object>> getAllFilters(HttpServletRequest request) {
        return DashBoardService.getAllFilters(request);
    }

    @PostMapping("/dashBoard/data")
    public BillsDataProjection getDashBoardData(@RequestBody FiltersDTO filters, HttpServletRequest request) {
        return DashBoardService.getDashBoardData(filters,request);
    }

    @PostMapping("/getAllBillsData")
    public Map<String,List<BillsDataProjection> > getAllBillsData(@RequestBody FiltersDTO filters,HttpServletRequest request) {
        return DashBoardService.getAllBillsData(filters,request);
    }

    @PostMapping("/getBillsTableData")
    public List<BillReport> getBillsTableData(@RequestBody FiltersDTO filters,HttpServletRequest request) {
        return DashBoardService.getBillsTableData(filters,request);
    }

    @PostMapping("/getInProcessBillsTableData")
    public List<InProcessBillsProjection> getInProcessBillsTableData(@RequestBody FiltersDTO filters, HttpServletRequest request) {
        return DashBoardService.getInProcessBillsTableData(filters,request);
    }

}

