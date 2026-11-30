package com.nguyentandung.stockflow.wms.catalog.api;

import static com.nguyentandung.stockflow.wms.catalog.application.UnitModels.*;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Set;

import com.nguyentandung.stockflow.wms.catalog.application.QuantityConversionService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitConversionService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitService;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class UnitController {
    private static final String UNITS = "/units";
    private static final String CONVERSIONS = "/unit-conversions";
    private static final Set<String> UNIT_FILTERS = Set.of("search", "status", "page", "size", "sort");
    private static final Set<String> CONVERSION_FILTERS = Set.of("status", "scope", "productId", "fromUnitId",
            "toUnitId", "page", "size", "sort");
    private final UnitService units;
    private final UnitConversionService conversions;
    private final QuantityConversionService quantities;

    UnitController(UnitService units, UnitConversionService conversions, QuantityConversionService quantities) {
        this.units = units;
        this.conversions = conversions;
        this.quantities = quantities;
    }

    @GetMapping(UNITS)
    ApiResponse<CatalogPage<UnitView>> listUnits(@RequestParam(defaultValue = "") @Size(max = 80) String search,
            @RequestParam(defaultValue = "ACTIVE") String status, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id,asc") String sort,
            @RequestParam MultiValueMap<String, String> parameters) {
        validateParameters(parameters, UNIT_FILTERS);
        return ok(units.list(search, status, page, size, sort));
    }

    @GetMapping(UNITS + "/{id}")
    ApiResponse<UnitView> unit(@PathVariable @Positive long id) {
        return ok(units.get(id));
    }

    @PostMapping(UNITS)
    ResponseEntity<ApiResponse<UnitView>> createUnit(@Valid @RequestBody CreateUnit request) {
        var unit = units.create(request);
        return ResponseEntity.created(URI.create("/api/v1" + UNITS + "/" + unit.id())).body(ok(unit));
    }

    @PutMapping(UNITS + "/{id}")
    ApiResponse<UnitView> updateUnit(@PathVariable @Positive long id, @Valid @RequestBody UpdateUnit request) {
        return ok(units.update(id, request));
    }

    @PatchMapping(UNITS + "/{id}/status")
    ApiResponse<UnitView> unitStatus(@PathVariable @Positive long id, @Valid @RequestBody ChangeStatus request) {
        return ok(units.changeStatus(id, request));
    }

    @GetMapping(CONVERSIONS)
    ApiResponse<CatalogPage<ConversionView>> listConversions(@RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "ALL") Scope scope, @RequestParam(required = false) @Positive Long productId,
            @RequestParam(required = false) @Positive Long fromUnitId,
            @RequestParam(required = false) @Positive Long toUnitId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id,asc") String sort,
            @RequestParam MultiValueMap<String, String> parameters) {
        validateParameters(parameters, CONVERSION_FILTERS);
        return ok(conversions.list(status, scope, productId, fromUnitId, toUnitId, page, size, sort));
    }

    @GetMapping(CONVERSIONS + "/{id}")
    ApiResponse<ConversionView> conversion(@PathVariable @Positive long id) {
        return ok(conversions.get(id));
    }

    @PostMapping(CONVERSIONS)
    ResponseEntity<ApiResponse<ConversionView>> createConversion(@Valid @RequestBody CreateConversion request) {
        var conversion = conversions.create(request);
        return ResponseEntity.created(URI.create("/api/v1" + CONVERSIONS + "/" + conversion.id())).body(ok(conversion));
    }

    @PutMapping(CONVERSIONS + "/{id}")
    ApiResponse<ConversionView> updateConversion(@PathVariable @Positive long id,
            @Valid @RequestBody UpdateConversion request) {
        return ok(conversions.update(id, request));
    }

    @PatchMapping(CONVERSIONS + "/{id}/status")
    ApiResponse<ConversionView> conversionStatus(@PathVariable @Positive long id, @Valid @RequestBody ChangeStatus request) {
        return ok(conversions.changeStatus(id, request));
    }

    @GetMapping(CONVERSIONS + "/quantity")
    ApiResponse<QuantityView> preview(@RequestParam @Positive long fromUnitId, @RequestParam @Positive long toUnitId,
            @RequestParam(required = false) @Positive Long productId, @RequestParam BigDecimal quantity,
            @RequestParam MultiValueMap<String, String> parameters) {
        validateParameters(parameters, Set.of("fromUnitId", "toUnitId", "productId", "quantity"));
        return ok(quantities.convert(fromUnitId, toUnitId, productId, quantity));
    }

    private void validateParameters(MultiValueMap<String, String> parameters, Set<String> allowed) {
        if (parameters.entrySet().stream()
                .anyMatch(entry -> !allowed.contains(entry.getKey()) || entry.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated query parameter");
        }
    }

    private <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success("Success", data);
    }
}
