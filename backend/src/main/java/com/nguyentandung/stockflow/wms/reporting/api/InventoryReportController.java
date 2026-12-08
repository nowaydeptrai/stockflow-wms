package com.nguyentandung.stockflow.wms.reporting.api;

import com.nguyentandung.stockflow.wms.reporting.application.InventoryReports;
import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports/inventory")
class InventoryReportController {
    private final InventoryReports reports;

    InventoryReportController(InventoryReports reports) {
        this.reports = reports;
    }

    @GetMapping("/quantities")
    ApiResponse<?> quantities(@RequestParam MultiValueMap<String, String> parameters) {
        return ApiResponse.success("Success", reports.quantities(ReportRequest.parse(ReportRequest.Kind.QUANTITIES, parameters)));
    }

    @GetMapping("/valuations")
    ApiResponse<?> valuations(@RequestParam MultiValueMap<String, String> parameters) {
        return ApiResponse.success("Success", reports.valuations(ReportRequest.parse(ReportRequest.Kind.VALUATIONS, parameters)));
    }

    @GetMapping("/movements")
    ApiResponse<?> movements(@RequestParam MultiValueMap<String, String> parameters) {
        return ApiResponse.success("Success", reports.movements(ReportRequest.parse(ReportRequest.Kind.MOVEMENTS, parameters)));
    }
}
