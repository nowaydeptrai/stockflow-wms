package com.nguyentandung.stockflow.wms.warehouse.api;

import static com.nguyentandung.stockflow.wms.warehouse.application.WarehouseModels.*;

import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseService;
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
@RequestMapping("/api/v1/warehouses")
class WarehouseController {
    private static final Set<String> FILTERS = Set.of("search", "status", "page", "size", "sort");
    private final WarehouseService warehouses;

    WarehouseController(WarehouseService warehouses) {
        this.warehouses = warehouses;
    }

    @GetMapping
    ApiResponse<WarehousePage> list(@RequestParam(defaultValue = "") @Size(max = 80)
            @Pattern(regexp = "[^\\p{Cc}]*") String search, @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id,asc") String sort, @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream()
                .anyMatch(entry -> !FILTERS.contains(entry.getKey()) || entry.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated warehouse parameter");
        }
        return ok(warehouses.list(search, status, page, size, sort));
    }

    @GetMapping("/{id}")
    ApiResponse<WarehouseView> get(@PathVariable @Positive long id) {
        return ok(warehouses.get(id));
    }

    @PostMapping
    ResponseEntity<ApiResponse<WarehouseView>> create(@RequestBody @Valid CreateWarehouse request) {
        var warehouse = warehouses.create(request);
        return ResponseEntity.created(URI.create("/api/v1/warehouses/" + warehouse.id())).body(ok(warehouse));
    }

    @PutMapping("/{id}")
    ApiResponse<WarehouseView> update(@PathVariable @Positive long id, @RequestBody @Valid UpdateWarehouse request) {
        return ok(warehouses.update(id, request));
    }

    @PatchMapping("/{id}/status")
    ApiResponse<WarehouseView> status(@PathVariable @Positive long id, @RequestBody @Valid ChangeStatus request) {
        return ok(warehouses.changeStatus(id, request));
    }

    private static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success("Success", data);
    }
}
