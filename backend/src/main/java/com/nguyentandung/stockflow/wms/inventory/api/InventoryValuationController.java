package com.nguyentandung.stockflow.wms.inventory.api;

import com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.InventoryPage;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.Paging;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryValuationQueryService;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryValuationQueryService.View;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/inventory/valuations")
class InventoryValuationController {
    private static final Set<String> FILTERS = Set.of("warehouseId", "productId", "page", "size");
    private final InventoryValuationQueryService service;

    InventoryValuationController(InventoryValuationQueryService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<InventoryPage<View>> list(
            @RequestParam(required = false) @Positive Long warehouseId,
            @RequestParam(required = false) @Positive Long productId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(e -> !FILTERS.contains(e.getKey())
                || e.getValue().size() != 1 || e.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported, repeated or empty valuation parameter");
        }
        return ApiResponse.success("Success", service.list(warehouseId, productId, new Paging(page, size, "warehouseId,productId")));
    }
}
