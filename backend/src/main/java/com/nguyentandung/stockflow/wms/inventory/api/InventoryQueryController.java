package com.nguyentandung.stockflow.wms.inventory.api;

import static com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.*;

import com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryService;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/inventory")
class InventoryQueryController {
    private static final Set<String> BALANCE_FILTERS = Set.of("productId", "sku", "warehouseId", "locationId",
            "batchId", "minPhysicalQuantity", "minAvailableQuantity", "page", "size", "sort");
    private static final Set<String> AVAILABILITY_FILTERS = Set.of("productId", "warehouseId", "locationId",
            "batchId", "page", "size", "sort");
    private static final Set<String> BATCH_FILTERS = Set.of("productId", "warehouseId", "batchNumber", "page", "size", "sort");

    private final InventoryQueryService inventory;

    InventoryQueryController(InventoryQueryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/balances")
    ApiResponse<InventoryPage<BalanceView>> balances(@RequestParam(required = false) @Positive Long productId,
            @RequestParam(required = false) @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]{0,79}") String sku,
            @RequestParam(required = false) @Positive Long warehouseId,
            @RequestParam(required = false) @Positive Long locationId,
            @RequestParam(required = false) @Positive Long batchId,
            @RequestParam(required = false) @PositiveOrZero @Digits(integer = 14, fraction = 6)
            BigDecimal minPhysicalQuantity,
            @RequestParam(required = false) @PositiveOrZero @Digits(integer = 14, fraction = 6)
            BigDecimal minAvailableQuantity,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100)
            int size, @RequestParam(required = false) String sort, @RequestParam MultiValueMap<String, String> params) {
        validateParams(params, BALANCE_FILTERS);
        var filter = new BalanceFilter(productId, sku, new Coordinates(warehouseId, locationId, batchId),
                minPhysicalQuantity, minAvailableQuantity);
        return ApiResponse.success("Success", inventory.balances(filter, new Paging(page, size, sort)));
    }

    @GetMapping("/balances/{id}")
    ApiResponse<BalanceView> balance(@PathVariable @Positive long id, @RequestParam MultiValueMap<String, String> params) {
        validateParams(params, Set.of());
        return ApiResponse.success("Success", inventory.balance(id));
    }

    @GetMapping("/availability")
    ApiResponse<InventoryPage<AvailabilityView>> availability(@RequestParam @Positive long productId,
            @RequestParam(required = false) @Positive Long warehouseId,
            @RequestParam(required = false) @Positive Long locationId,
            @RequestParam(required = false) @Positive Long batchId,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100)
            int size, @RequestParam(required = false) String sort, @RequestParam MultiValueMap<String, String> params) {
        validateParams(params, AVAILABILITY_FILTERS);
        return ApiResponse.success("Success", inventory.availability(productId, new Coordinates(warehouseId, locationId,
                batchId), new Paging(page, size, sort)));
    }

    @GetMapping("/batches")
    ApiResponse<InventoryPage<BatchView>> batches(@RequestParam(required = false) @Positive Long productId,
            @RequestParam(required = false) @Positive Long warehouseId,
            @RequestParam(required = false) String batchNumber,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) String sort, @RequestParam MultiValueMap<String, String> params) {
        validateParams(params, BATCH_FILTERS);
        return ApiResponse.success("Success", inventory.batches(productId, warehouseId, batchNumber,
                new Paging(page, size, sort)));
    }

    @GetMapping("/batches/{id}")
    ApiResponse<BatchView> batch(@PathVariable @Positive long id, @RequestParam MultiValueMap<String, String> params) {
        validateParams(params, Set.of());
        return ApiResponse.success("Success", inventory.batch(id));
    }

    private static void validateParams(MultiValueMap<String, String> params, Set<String> allowed) {
        if (params.entrySet().stream().anyMatch(entry -> !allowed.contains(entry.getKey())
                || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported, repeated or empty inventory parameter");
        }
    }
}
