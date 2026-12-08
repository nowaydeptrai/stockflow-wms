package com.nguyentandung.stockflow.wms.reporting.api;

import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportRequest;
import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportRequest.Kind;
import com.nguyentandung.stockflow.wms.reporting.application.OperationsReports;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
class OperationsReportController {
    private final OperationsReports reports;

    OperationsReportController(OperationsReports reports) {
        this.reports = reports;
    }

    @GetMapping("/warehouses")
    ApiResponse<?> warehouses(@RequestParam MultiValueMap<String, String> filters) {
        return ApiResponse.success("Success", reports.warehouses(OperationsReportRequest.parse(Kind.WAREHOUSE, filters)));
    }

    @GetMapping("/batches")
    ApiResponse<?> batches(@RequestParam MultiValueMap<String, String> filters) {
        return ApiResponse.success("Success", reports.batches(OperationsReportRequest.parse(Kind.BATCH, filters)));
    }

    @GetMapping("/stocktaking")
    ApiResponse<?> stocktaking(@RequestParam MultiValueMap<String, String> filters) {
        return ApiResponse.success("Success", reports.stocktaking(OperationsReportRequest.parse(Kind.STOCKTAKING, filters)));
    }
}
