package com.nguyentandung.stockflow.wms.purchasing.api;

import static com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels.*;

import com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderService;
import com.nguyentandung.stockflow.wms.purchasing.application.PurchaseFulfillmentService;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.Instant;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(PurchaseOrderController.PATH)
class PurchaseOrderController {
    static final String PATH = "/api/v1/purchase-orders";
    private static final Set<String> FILTERS = Set.of("warehouseId", "supplierId", "status", "code",
            "createdFrom", "createdBefore", "page", "size", "sort");
    private final PurchaseOrderService orders;
    private final PurchaseFulfillmentService fulfillment;

    PurchaseOrderController(PurchaseOrderService orders, PurchaseFulfillmentService fulfillment) {
        this.orders = orders;
        this.fulfillment = fulfillment;
    }

    @GetMapping
    ApiResponse<Page> list(@RequestParam(required = false) @Positive Long warehouseId,
                           @RequestParam(required = false) @Positive Long supplierId,
                           @RequestParam(required = false) DocumentStatus status,
                           @RequestParam(required = false) @Size(max = 60) String code,
                           @RequestParam(required = false) Instant createdFrom,
                           @RequestParam(required = false) Instant createdBefore,
                           @RequestParam(defaultValue = "0") @Min(0) int page,
                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                           @RequestParam(defaultValue = "createdAt,desc") String sort,
                           @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(e -> !FILTERS.contains(e.getKey()) || e.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated purchase order parameter");
        }
        return ok(orders.list(new Filter(warehouseId, supplierId, status, code, createdFrom, createdBefore,
                page, size, sort)));
    }

    @GetMapping("/{id}")
    ApiResponse<Detail> get(@PathVariable @Positive long id) {
        return ok(orders.get(id));
    }

    @GetMapping("/{id}/fulfillment")
    ApiResponse<PurchaseFulfillmentService.View> fulfillment(
            @PathVariable @Positive long id,
            @RequestParam(required = false) @Positive Long receiptId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(entry -> !Set.of("receiptId", "page", "size").contains(entry.getKey())
                || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated fulfillment parameter");
        }
        return ok(fulfillment.get(id, receiptId, page, size));
    }

    @PostMapping
    ResponseEntity<ApiResponse<Detail>> create(@Valid @RequestBody Create request) {
        var order = orders.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + order.order().id())).body(ok(order));
    }

    @PatchMapping("/{id}")
    ApiResponse<Detail> update(@PathVariable @Positive long id, @Valid @RequestBody Update request) {
        return ok(orders.update(id, request));
    }

    @PostMapping("/{id}/submit")
    ApiResponse<Detail> submit(@PathVariable @Positive long id, @Valid @RequestBody Transition request) {
        return ok(orders.submit(id, request));
    }

    @PostMapping("/{id}/approve")
    ApiResponse<Detail> approve(@PathVariable @Positive long id, @Valid @RequestBody Transition request) {
        return ok(orders.approve(id, request));
    }

    @PostMapping("/{id}/cancel")
    ApiResponse<Detail> cancel(@PathVariable @Positive long id, @Valid @RequestBody Cancel request) {
        return ok(orders.cancel(id, request));
    }

    private <T> ApiResponse<T> ok(T value) {
        return ApiResponse.success("Success", value);
    }
}
