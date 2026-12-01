package com.nguyentandung.stockflow.wms.warehouse.api;

import static com.nguyentandung.stockflow.wms.warehouse.application.LocationModels.*;

import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import com.nguyentandung.stockflow.wms.warehouse.application.LocationService;
import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseModels.ChangeStatus;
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
@RequestMapping("/api/v1/warehouses/{warehouseId}/locations")
class LocationController {
    private static final Set<String> FILTERS = Set.of("search", "status", "page", "size", "sort");
    private final LocationService locations;

    LocationController(LocationService locations) {
        this.locations = locations;
    }

    @GetMapping
    ApiResponse<LocationPage> list(@PathVariable @Positive long warehouseId, @RequestParam(defaultValue = "") @Size(max = 80)
            @Pattern(regexp = "[^\\p{Cc}]*") String search, @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id,asc") String sort, @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream()
                .anyMatch(entry -> !FILTERS.contains(entry.getKey()) || entry.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated location parameter");
        }
        return ok(locations.list(warehouseId, search, status, page, size, sort));
    }

    @GetMapping("/{locationId}")
    ApiResponse<LocationView> get(@PathVariable @Positive long warehouseId, @PathVariable @Positive long locationId) {
        return ok(locations.get(warehouseId, locationId));
    }

    @PostMapping
    ResponseEntity<ApiResponse<LocationView>> create(@PathVariable @Positive long warehouseId, @RequestBody @Valid CreateLocation request) {
        var location = locations.create(warehouseId, request);
        return ResponseEntity.created(URI.create("/api/v1/warehouses/" + warehouseId + "/locations/" + location.id())).body(ok(location));
    }

    @PutMapping("/{locationId}")
    ApiResponse<LocationView> update(@PathVariable @Positive long warehouseId, @PathVariable @Positive long locationId, @RequestBody @Valid UpdateLocation request) {
        return ok(locations.update(warehouseId, locationId, request));
    }

    @PatchMapping("/{locationId}/status")
    ApiResponse<LocationView> status(@PathVariable @Positive long warehouseId, @PathVariable @Positive long locationId, @RequestBody @Valid ChangeStatus request) {
        return ok(locations.changeStatus(warehouseId, locationId, request));
    }

    private static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success("Success", data);
    }
}
