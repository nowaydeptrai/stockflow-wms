package com.nguyentandung.stockflow.wms.reporting.api;

import com.nguyentandung.stockflow.wms.reporting.application.DashboardRequest;
import com.nguyentandung.stockflow.wms.reporting.application.DashboardReports;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DashboardController {
    private final DashboardReports reports;

    DashboardController(DashboardReports reports) {
        this.reports = reports;
    }

    @GetMapping("/api/v1/reports/dashboard")
    ApiResponse<?> dashboard(@RequestParam MultiValueMap<String, String> filters) {
        return ApiResponse.success("Success", reports.read(DashboardRequest.parse(filters)));
    }
}
