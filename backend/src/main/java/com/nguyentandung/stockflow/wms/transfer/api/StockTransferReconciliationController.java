package com.nguyentandung.stockflow.wms.transfer.api;

import com.nguyentandung.stockflow.wms.reconciliation.api.ReconciliationPage;
import com.nguyentandung.stockflow.wms.reconciliation.application.ReconciliationModels.Result;
import com.nguyentandung.stockflow.wms.reconciliation.application.StockReconciliationService;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.constraints.Positive;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(StockTransferController.PATH)
class StockTransferReconciliationController {
    private final StockReconciliationService reconciliation;

    StockTransferReconciliationController(StockReconciliationService reconciliation) {
        this.reconciliation = reconciliation;
    }

    @GetMapping("/{id}/reconciliation")
    ApiResponse<Result> get(@PathVariable @Positive long id, @RequestParam MultiValueMap<String, String> parameters) {
        var page = ReconciliationPage.parse(parameters);
        return ApiResponse.success("Success", reconciliation.transfer(id, page.after(), page.limit()));
    }
}
