package com.nguyentandung.stockflow.wms.reporting.api;

import com.nguyentandung.stockflow.wms.reporting.application.OrderReportRequest;
import com.nguyentandung.stockflow.wms.reporting.application.OrderReports;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports")
class OrderReportController {
    private final OrderReports reports;

    OrderReportController(OrderReports reports) { this.reports=reports; }

    @GetMapping("/purchasing")
    ApiResponse<?> purchases(@RequestParam MultiValueMap<String,String> filters) {
        return ApiResponse.success("Success",reports.list(OrderReportRequest.parse(OrderReportRequest.Family.PURCHASING,filters)));
    }

    @GetMapping("/sales")
    ApiResponse<?> sales(@RequestParam MultiValueMap<String,String> filters) {
        return ApiResponse.success("Success",reports.list(OrderReportRequest.parse(OrderReportRequest.Family.SALES,filters)));
    }
}
