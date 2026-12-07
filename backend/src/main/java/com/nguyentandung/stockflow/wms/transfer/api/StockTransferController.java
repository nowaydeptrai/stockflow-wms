package com.nguyentandung.stockflow.wms.transfer.api;

import static com.nguyentandung.stockflow.wms.transfer.application.StockTransferModels.*;

import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import com.nguyentandung.stockflow.wms.transfer.application.StockTransferDraftService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(StockTransferController.PATH)
class StockTransferController {
    static final String PATH = "/api/v1/stock-transfers";
    private static final Set<String> FILTERS = Set.of("sourceWarehouseId", "destinationWarehouseId",
            "status", "code", "page", "size", "sort");
    private final StockTransferDraftService transfers;

    StockTransferController(StockTransferDraftService transfers) {
        this.transfers = transfers;
    }

    @GetMapping
    ApiResponse<Page> list(@RequestParam(required = false) @Positive Long sourceWarehouseId,
                           @RequestParam(required = false) @Positive Long destinationWarehouseId,
                           @RequestParam(required = false) DocumentStatus status,
                           @RequestParam(required = false) @Size(max = 60) String code,
                           @RequestParam(defaultValue = "0") @Min(0) int page,
                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                           @RequestParam(defaultValue = "createdAt,desc") String sort,
                           @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(entry -> !FILTERS.contains(entry.getKey())
                || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated transfer parameter");
        }
        return ok(transfers.list(new Filter(sourceWarehouseId, destinationWarehouseId, status, code, page, size, sort)));
    }

    @GetMapping("/{id}")
    ApiResponse<Detail> get(@PathVariable @Positive long id) {
        return ok(transfers.get(id));
    }

    @PostMapping
    ResponseEntity<ApiResponse<Object>> create(@Valid @RequestBody Create request) {
        var created = transfers.create(request);
        long id = created instanceof Detail detail ? detail.document().id() : ((Summary) created).id();
        return ResponseEntity.created(URI.create(PATH + "/" + id)).body(ok(created));
    }

    @PatchMapping("/{id}")
    ApiResponse<Object> update(@PathVariable @Positive long id, @Valid @RequestBody Patch request) {
        return ok(transfers.update(id, request));
    }

    @PostMapping("/{id}/submit")
    ApiResponse<Object> submit(@PathVariable @Positive long id, @Valid @RequestBody Transition request) {
        return ok(transfers.submit(id, request.version()));
    }

    @PostMapping("/{id}/approve")
    ApiResponse<Object> approve(@PathVariable @Positive long id, @Valid @RequestBody Transition request) {
        return ok(transfers.approve(id, request.version()));
    }

    @PostMapping("/{id}/cancel")
    ApiResponse<Object> cancel(@PathVariable @Positive long id, @Valid @RequestBody Cancel request) {
        return ok(transfers.cancel(id, request.version(), request.reason()));
    }

    @PostMapping(value = "/{id}/post", consumes = "application/json")
    ApiResponse<Posted> post(@PathVariable @Positive long id, @RequestBody String body,
                             jakarta.servlet.http.HttpServletRequest request) {
        var input = com.nguyentandung.stockflow.wms.receiving.application.ReceiptPostingModels.Request.parse(
                java.util.Collections.list(request.getHeaders("Idempotency-Key")), body);
        return ok(transfers.post(id, input.version(), input.operationId()));
    }

    private static <T> ApiResponse<T> ok(T value) {
        return ApiResponse.success("Success", value);
    }
}
