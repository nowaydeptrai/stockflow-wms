package com.nguyentandung.stockflow.wms.catalog.api;

import static com.nguyentandung.stockflow.wms.catalog.application.PartnerModels.*;

import com.nguyentandung.stockflow.wms.catalog.application.CustomerService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.CatalogPage;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.ChangeStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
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
@RequestMapping("/api/v1/customers")
class CustomerController {
    private static final Set<String> FILTERS = Set.of("search", "status", "page", "size", "sort");
    private final CustomerService customers;

    CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    @GetMapping
    ApiResponse<CatalogPage<PartnerView>> list(@RequestParam(defaultValue = "") @Size(max = 80) String search,
            @RequestParam(defaultValue = "ACTIVE") String status, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id,asc") String sort, @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream()
                .anyMatch(entry -> !FILTERS.contains(entry.getKey()) || entry.getValue().size() != 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or repeated partner parameter");
        }
        return ok(customers.list(search, status, page, size, sort));
    }

    @GetMapping("/{id}")
    ApiResponse<PartnerView> get(@PathVariable @Positive long id) {
        return ok(customers.get(id));
    }

    @PostMapping
    ResponseEntity<ApiResponse<PartnerView>> create(@Valid @RequestBody CreatePartner request) {
        var partner = customers.create(request);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + partner.id())).body(ok(partner));
    }

    @PutMapping("/{id}")
    ApiResponse<PartnerView> update(@PathVariable @Positive long id, @Valid @RequestBody UpdatePartner request) {
        return ok(customers.update(id, request));
    }

    @PatchMapping("/{id}/status")
    ApiResponse<PartnerView> status(@PathVariable @Positive long id, @Valid @RequestBody ChangeStatus request) {
        return ok(customers.changeStatus(id, request));
    }

    private static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success("Success", data);
    }
}
