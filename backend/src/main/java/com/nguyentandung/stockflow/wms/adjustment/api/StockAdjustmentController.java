package com.nguyentandung.stockflow.wms.adjustment.api;

import static com.nguyentandung.stockflow.wms.adjustment.application.StockAdjustmentModels.*;

import com.nguyentandung.stockflow.wms.receiving.application.ReceiptPostingModels;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import com.nguyentandung.stockflow.wms.adjustment.application.StockAdjustmentDraftService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.Collections;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(StockAdjustmentController.PATH)
class StockAdjustmentController {
    static final String PATH = "/api/v1/stock-adjustments";
    private static final Set<String> FILTERS = Set.of("warehouseId",
            "status", "code", "page", "size", "sort");
    private final StockAdjustmentDraftService adjustments;

    StockAdjustmentController(StockAdjustmentDraftService adjustments) {
        this.adjustments = adjustments;
    }

    @GetMapping
    ApiResponse<Page> list(@RequestParam(required = false) @Positive Long warehouseId,
                           @RequestParam(required = false) DocumentStatus status,
                           @RequestParam(required = false) @Size(max = 60) String code,
                           @RequestParam(defaultValue = "0") @Min(0) int page,
                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                           @RequestParam(defaultValue = "createdAt,desc") String sort,
                           @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(entry -> !FILTERS.contains(entry.getKey())
                || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated adjustment parameter");
        }
        return ok(adjustments.list(new Filter(warehouseId, status, code, page, size, sort)));
    }

    @GetMapping("/{id}")
    ApiResponse<Detail> get(@PathVariable @Positive long id) {
        return ok(adjustments.get(id));
    }

    @PostMapping
    ResponseEntity<ApiResponse<Object>> create(@Valid @RequestBody Create request) {
        var created = adjustments.create(request);
        long id = created instanceof Detail detail ? detail.document().id() : ((Summary) created).id();
        return ResponseEntity.created(URI.create(PATH + "/" + id)).body(ok(created));
    }

    @PatchMapping("/{id}")
    ApiResponse<Object> update(@PathVariable @Positive long id, @Valid @RequestBody Patch request) {
        return ok(adjustments.update(id, request));
    }

    @PostMapping("/{id}/submit")
    ApiResponse<Object> submit(@PathVariable @Positive long id, @Valid @RequestBody Transition request) {
        return ok(adjustments.submit(id, request.version()));
    }

    @PostMapping("/{id}/approve")
    ApiResponse<Object> approve(@PathVariable @Positive long id, @Valid @RequestBody Transition request) {
        return ok(adjustments.approve(id, request.version()));
    }

    @PostMapping("/{id}/cancel")
    ApiResponse<Object> cancel(@PathVariable @Positive long id, @Valid @RequestBody Cancel request) {
        return ok(adjustments.cancel(id, request.version(), request.reason()));
    }

    @PostMapping(value = "/{id}/post", consumes = "application/json")
    ApiResponse<Posted> post(@PathVariable @Positive long id, @RequestBody String body, HttpServletRequest request) {
        var input = ReceiptPostingModels.Request.parse(Collections.list(request.getHeaders("Idempotency-Key")), body);
        return ok(adjustments.post(id, input.version(), input.operationId()));
    }

    private static <T> ApiResponse<T> ok(T value) {
        return ApiResponse.success("Success", value);
    }
}
