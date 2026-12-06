package com.nguyentandung.stockflow.wms.sales.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.sales.application.SalesAllocationService;
import com.nguyentandung.stockflow.wms.sales.application.SalesAllocationService.Operation;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore.Page;
import com.nguyentandung.stockflow.wms.shared.request.ExactIdentifier;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/sales-orders/{id}/reservations")
class SalesAllocationController {
    private static final Set<String> FILTERS = Set.of("salesOrderLineId", "page", "size");
    private static final Pattern UUID_TEXT = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private final SalesAllocationService allocations;

    SalesAllocationController(SalesAllocationService allocations) {
        this.allocations = allocations;
    }

    record Create(@ExactIdentifier @NotNull @Positive Long salesOrderLineId,
                  @ExactIdentifier @NotNull @Positive Long balanceId,
                  @NotNull @Positive @Digits(integer = 14, fraction = 6) BigDecimal baseQuantity) {
        @JsonAnySetter
        void unknown(String field, Object value) {
            throw new IllegalArgumentException("Unknown reservation field");
        }
    }

    @GetMapping
    ApiResponse<Page> list(@PathVariable @Positive long id,
                           @RequestParam(required = false) @Positive Long salesOrderLineId,
                           @RequestParam(defaultValue = "0") @Min(0) int page,
                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                           @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(entry -> !FILTERS.contains(entry.getKey())
                || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported reservation parameter");
        }
        return ApiResponse.success("Success", allocations.list(id, salesOrderLineId, page, size));
    }

    @PostMapping
    ApiResponse<Operation> create(@PathVariable @Positive long id, @RequestHeader HttpHeaders headers,
                                  @Valid @RequestBody Create request) {
        return ApiResponse.success("Success", allocations.create(id, request.salesOrderLineId(),
                request.balanceId(), request.baseQuantity(), operation(headers)));
    }

    @PostMapping("/{reservationId}/release")
    ApiResponse<Operation> release(@PathVariable @Positive long id, @PathVariable @Positive long reservationId,
                                   @RequestHeader HttpHeaders headers, @RequestBody(required = false) String body) {
        if (body != null && !body.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reservation release does not accept a request body");
        }
        return ApiResponse.success("Success", allocations.release(id, reservationId, operation(headers)));
    }

    private static UUID operation(HttpHeaders headers) {
        var values = headers.get("Idempotency-Key");
        if (values != null && values.size() == 1 && UUID_TEXT.matcher(values.getFirst()).matches()) {
            var value = UUID.fromString(values.getFirst());
            if (value.getMostSignificantBits() != 0 || value.getLeastSignificantBits() != 0) {
                return value;
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required");
    }
}
