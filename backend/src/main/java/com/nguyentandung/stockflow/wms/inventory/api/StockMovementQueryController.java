package com.nguyentandung.stockflow.wms.inventory.api;

import static com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.*;
import static com.nguyentandung.stockflow.wms.inventory.application.StockMovementQueryModels.*;

import com.nguyentandung.stockflow.wms.inventory.application.StockMovementQueryService;
import com.nguyentandung.stockflow.wms.inventory.domain.MovementType;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentType;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.OffsetDateTime;
import java.util.Set;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/inventory/movements")
class StockMovementQueryController {
    private static final Set<String> FILTERS = Set.of("productId", "warehouseId", "locationId", "batchId",
            "movementType", "direction", "postedFrom", "postedBefore", "sourceType", "sourceId", "sourceLineId",
            "postingKey", "page", "size", "sort");
    private final StockMovementQueryService service;

    StockMovementQueryController(StockMovementQueryService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<InventoryPage<View>> list(
            @RequestParam(required = false) @Positive Long productId,
            @RequestParam(required = false) @Positive Long warehouseId,
            @RequestParam(required = false) @Positive Long locationId,
            @RequestParam(required = false) @Positive Long batchId,
            @RequestParam(required = false) MovementType movementType,
            @RequestParam(required = false) Direction direction,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime postedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime postedBefore,
            @RequestParam(required = false) DocumentType sourceType,
            @RequestParam(required = false) @Positive Long sourceId,
            @RequestParam(required = false) @Positive Long sourceLineId,
            @RequestParam(required = false) @Pattern(regexp = "[^\\p{Cntrl}]{1,160}") String postingKey,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "postedAt,desc") String sort,
            @RequestParam MultiValueMap<String, String> parameters) {
        validate(parameters, FILTERS);
        var filter = new Filter(productId, warehouseId, locationId, batchId, movementType, direction,
                postedFrom, postedBefore, sourceType, sourceId, sourceLineId, postingKey);
        return ApiResponse.success("Success", service.list(filter, new Paging(page, size, sort)));
    }

    @GetMapping("/{id}")
    ApiResponse<View> detail(@PathVariable @Positive long id, @RequestParam MultiValueMap<String, String> parameters) {
        validate(parameters, Set.of());
        return ApiResponse.success("Success", service.detail(id));
    }

    private static void validate(MultiValueMap<String, String> parameters, Set<String> allowed) {
        if (parameters.entrySet().stream().anyMatch(e -> !allowed.contains(e.getKey())
                || e.getValue().size() != 1 || e.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported, repeated or empty movement parameter");
        }
    }
}
