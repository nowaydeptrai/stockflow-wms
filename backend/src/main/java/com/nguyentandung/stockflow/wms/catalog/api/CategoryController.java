package com.nguyentandung.stockflow.wms.catalog.api;

import static com.nguyentandung.stockflow.wms.catalog.application.CategoryModels.*;

import java.net.URI;
import java.util.List;
import java.util.Set;

import com.nguyentandung.stockflow.wms.catalog.application.CategoryService;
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
@RequestMapping("/api/v1/categories")
class CategoryController {
    private static final Set<String> LIST_PARAMETERS = Set.of("search", "status", "parentId", "root",
            "page", "size", "sort");
    private final CategoryService categories;

    CategoryController(CategoryService categories) {
        this.categories = categories;
    }

    @GetMapping
    ApiResponse<CategoryPage> list(@RequestParam(defaultValue = "") @Size(max = 80) String search,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(required = false) @Positive Long parentId,
            @RequestParam(required = false) Boolean root,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id,asc") String sort,
            @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream()
                .anyMatch(entry -> !LIST_PARAMETERS.contains(entry.getKey()) || entry.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated category parameter");
        }
        return ok(categories.list(search, status, parentId, root, page, size, sort));
    }

    @GetMapping("/{id}")
    ApiResponse<CategoryView> get(@PathVariable @Positive long id) {
        return ok(categories.get(id));
    }

    @GetMapping("/tree")
    ApiResponse<List<CategoryNode>> tree() {
        return ok(categories.tree());
    }

    @PostMapping
    ResponseEntity<ApiResponse<CategoryView>> create(@Valid @RequestBody CreateCategory request) {
        var category = categories.create(request);
        return ResponseEntity.created(URI.create("/api/v1/categories/" + category.id())).body(ok(category));
    }

    @PutMapping("/{id}")
    ApiResponse<CategoryView> update(@PathVariable @Positive long id, @Valid @RequestBody UpdateCategory request) {
        return ok(categories.update(id, request));
    }

    @PatchMapping("/{id}/status")
    ApiResponse<CategoryView> changeStatus(@PathVariable @Positive long id,
            @Valid @RequestBody ChangeCategoryStatus request) {
        return ok(categories.changeStatus(id, request));
    }

    private <T> ApiResponse<T> ok(T value) {
        return ApiResponse.success("Success", value);
    }
}
