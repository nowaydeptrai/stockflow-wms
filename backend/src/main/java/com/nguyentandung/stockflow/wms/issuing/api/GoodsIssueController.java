package com.nguyentandung.stockflow.wms.issuing.api;

import static com.nguyentandung.stockflow.wms.issuing.application.GoodsIssueModels.*;

import com.nguyentandung.stockflow.wms.issuing.application.GoodsIssueService;
import com.nguyentandung.stockflow.wms.sales.application.SalesOrderModels.Cancel;
import com.nguyentandung.stockflow.wms.sales.application.SalesOrderModels.Transition;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.Instant;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class GoodsIssueController {
    private static final String PATH = "/api/v1/goods-issues";
    private static final Set<String> FILTERS = Set.of("warehouseId", "salesOrderId", "customerId", "status", "code",
            "createdFrom", "createdBefore", "page", "size", "sort");
    private final GoodsIssueService issues;

    GoodsIssueController(GoodsIssueService issues) {
        this.issues = issues;
    }

    @GetMapping(PATH)
    ApiResponse<Page> list(@RequestParam(required = false) @Positive Long warehouseId,
                           @RequestParam(required = false) @Positive Long salesOrderId,
                           @RequestParam(required = false) @Positive Long customerId,
                           @RequestParam(required = false) DocumentStatus status,
                           @RequestParam(required = false) @Size(max = 60) String code,
                           @RequestParam(required = false) Instant createdFrom,
                           @RequestParam(required = false) Instant createdBefore,
                           @RequestParam(defaultValue = "0") @Min(0) int page,
                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                           @RequestParam(defaultValue = "createdAt,desc") String sort,
                           @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(entry -> !FILTERS.contains(entry.getKey())
                || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported goods issue parameter");
        }
        return ok(issues.list(new Filter(warehouseId, salesOrderId, customerId, status, code, createdFrom, createdBefore,
                page, size, sort)));
    }

    @GetMapping(PATH + "/{id}")
    ApiResponse<Detail> get(@PathVariable @Positive long id) {
        return ok(issues.get(id));
    }

    @PostMapping(PATH)
    ResponseEntity<ApiResponse<Detail>> create(@RequestBody @Valid Create input) {
        var detail = issues.create(input);
        return ResponseEntity.created(URI.create(PATH + "/" + detail.issue().id())).body(ok(detail));
    }

    @PatchMapping(PATH + "/{id}")
    ApiResponse<Detail> edit(@PathVariable @Positive long id, @RequestBody @Valid Edit input) {
        return ok(issues.edit(id, input));
    }

    @PostMapping(PATH + "/{id}/submit")
    ApiResponse<Detail> submit(@PathVariable @Positive long id, @RequestBody @Valid Submit input) {
        return ok(issues.submit(id, input));
    }

    @PostMapping(PATH + "/{id}/approve")
    ApiResponse<Detail> approve(@PathVariable @Positive long id, @RequestBody @Valid Transition input) {
        return ok(issues.approve(id, input));
    }

    @PostMapping(PATH + "/{id}/cancel")
    ApiResponse<Detail> cancel(@PathVariable @Positive long id, @RequestBody @Valid Cancel input) {
        return ok(issues.cancel(id, input));
    }

    @PostMapping("/api/v1/sales-orders/{orderId}/reservations/{reservationId}/preselection")
    ResponseEntity<ApiResponse<Selection>> preselect(@PathVariable @Positive long orderId,
            @PathVariable @Positive long reservationId, @RequestBody @Valid Select input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ok(issues.preselect(orderId, reservationId, input.recipientUserId())));
    }

    @PostMapping(value = PATH + "/{id}/post", consumes = "application/json")
    ApiResponse<com.nguyentandung.stockflow.wms.issuing.application.GoodsIssuePosting.Result> post(
            @PathVariable @Positive long id, @RequestBody String body, jakarta.servlet.http.HttpServletRequest request) {
        var input = com.nguyentandung.stockflow.wms.receiving.application.ReceiptPostingModels.Request.parse(
                java.util.Collections.list(request.getHeaders("Idempotency-Key")), body);
        return ok(issues.post(id, input.version(), input.operationId()));
    }

    private static <T> ApiResponse<T> ok(T value) {
        return ApiResponse.success("Success", value);
    }
}
