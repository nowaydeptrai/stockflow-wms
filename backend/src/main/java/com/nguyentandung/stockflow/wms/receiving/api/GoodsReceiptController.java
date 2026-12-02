package com.nguyentandung.stockflow.wms.receiving.api;

import static com.nguyentandung.stockflow.wms.receiving.application.GoodsReceiptModels.*;

import com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels.Cancel;
import com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels.Transition;
import com.nguyentandung.stockflow.wms.receiving.application.GoodsReceiptService;
import com.nguyentandung.stockflow.wms.receiving.application.ReceiptPostingModels;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Instant;
import java.util.Set;
import java.util.Collections;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(GoodsReceiptController.PATH)
class GoodsReceiptController {
    static final String PATH = "/api/v1/goods-receipts";
    private static final Set<String> FILTERS = Set.of("warehouseId", "supplierId", "purchaseOrderId",
            "status", "code", "createdFrom", "createdBefore", "page", "size", "sort");
    private final GoodsReceiptService receipts;

    GoodsReceiptController(GoodsReceiptService receipts) {
        this.receipts = receipts;
    }

    @GetMapping
    ApiResponse<Page> list(@RequestParam(required = false) @Positive Long warehouseId,
                           @RequestParam(required = false) @Positive Long supplierId,
                           @RequestParam(required = false) @Positive Long purchaseOrderId,
                           @RequestParam(required = false) DocumentStatus status,
                           @RequestParam(required = false) @Size(max = 60) String code,
                           @RequestParam(required = false) Instant createdFrom,
                           @RequestParam(required = false) Instant createdBefore,
                           @RequestParam(defaultValue = "0") @Min(0) int page,
                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                           @RequestParam(defaultValue = "createdAt,desc") String sort,
                           @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(e -> !FILTERS.contains(e.getKey()) || e.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated goods receipt parameter");
        }
        return ok(receipts.list(new Filter(warehouseId, supplierId, purchaseOrderId, status, code,
                createdFrom, createdBefore, page, size, sort)));
    }

    @GetMapping("/{id}")
    ApiResponse<Detail> get(@PathVariable @Positive long id) {
        return ok(receipts.get(id));
    }

    @PostMapping
    ResponseEntity<ApiResponse<Detail>> create(@Valid @RequestBody Create request) {
        var receipt = receipts.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + receipt.receipt().id())).body(ok(receipt));
    }

    @PatchMapping("/{id}")
    ApiResponse<Detail> edit(@PathVariable @Positive long id, @Valid @RequestBody Edit request) {
        return ok(receipts.edit(id, request));
    }

    @PostMapping("/{id}/submit")
    ApiResponse<Detail> submit(@PathVariable @Positive long id, @Valid @RequestBody Submit request) {
        return ok(receipts.submit(id, request));
    }

    @PostMapping("/{id}/approve")
    ApiResponse<Detail> approve(@PathVariable @Positive long id, @Valid @RequestBody Transition request) {
        return ok(receipts.approve(id, request));
    }

    @PostMapping("/{id}/cancel")
    ApiResponse<Detail> cancel(@PathVariable @Positive long id, @Valid @RequestBody Cancel request) {
        return ok(receipts.cancel(id, request));
    }

    @PostMapping(value = "/{id}/post", consumes = "application/json")
    ApiResponse<ReceiptPostingModels.Result> post(@PathVariable @Positive long id, @RequestBody String body,
                                                  HttpServletRequest request) {
        var input = ReceiptPostingModels.Request.parse(Collections.list(request.getHeaders("Idempotency-Key")), body);
        return ok(receipts.post(id, input));
    }

    private <T> ApiResponse<T> ok(T value) {
        return ApiResponse.success("Success", value);
    }
}
