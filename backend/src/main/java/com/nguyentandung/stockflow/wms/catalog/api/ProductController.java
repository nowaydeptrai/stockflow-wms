package com.nguyentandung.stockflow.wms.catalog.api;

import static com.nguyentandung.stockflow.wms.catalog.application.ProductModels.*;

import java.net.URI;
import java.util.Set;

import com.nguyentandung.stockflow.wms.catalog.application.ProductService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.ChangeStatus;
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
@RequestMapping("/api/v1/products")
class ProductController {
    private static final Set<String> FILTERS = Set.of("search", "status", "categoryId", "baseUnitId", "trackBatch",
            "trackExpiry", "page", "size", "sort");
    private final ProductService products;

    ProductController(ProductService products) {
        this.products = products;
    }

    @GetMapping
    ApiResponse<ProductPage> list(@RequestParam(defaultValue = "") @Size(max = 80) String search,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(required = false) @Positive Long categoryId,
            @RequestParam(required = false) @Positive Long baseUnitId,
            @RequestParam(required = false) Boolean trackBatch, @RequestParam(required = false) Boolean trackExpiry,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id,asc") String sort,
            @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream()
                .anyMatch(entry -> !FILTERS.contains(entry.getKey()) || entry.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated product parameter");
        }
        return ok(products.list(search, status, categoryId, baseUnitId, trackBatch, trackExpiry, page, size, sort));
    }

    @GetMapping("/{id}")
    ApiResponse<ProductView> get(@PathVariable @Positive long id) {
        return ok(products.get(id));
    }

    @GetMapping("/sku/{sku}")
    ApiResponse<ProductView> getBySku(@PathVariable String sku) {
        return ok(products.getBySku(sku));
    }

    @PostMapping
    ResponseEntity<ApiResponse<ProductView>> create(@Valid @RequestBody CreateProduct request) {
        var product = products.create(request);
        return ResponseEntity.created(URI.create("/api/v1/products/" + product.id())).body(ok(product));
    }

    @PutMapping("/{id}")
    ApiResponse<ProductView> update(@PathVariable @Positive long id, @Valid @RequestBody UpdateProduct request) {
        return ok(products.update(id, request));
    }

    @PatchMapping("/{id}/status")
    ApiResponse<ProductView> status(@PathVariable @Positive long id, @Valid @RequestBody ChangeStatus request) {
        return ok(products.changeStatus(id, request));
    }

    private <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success("Success", data);
    }
}
