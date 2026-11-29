package com.nguyentandung.stockflow.wms.auth.api;

import static com.nguyentandung.stockflow.wms.auth.application.AdminModels.*;

import java.net.URI;
import java.util.List;

import com.nguyentandung.stockflow.wms.auth.application.UserAdministrationService;
import com.nguyentandung.stockflow.wms.auth.domain.AccountStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users")
class UserAdministrationController {
    private final UserAdministrationService service;

    UserAdministrationController(UserAdministrationService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<UserPage> list(@RequestParam(defaultValue = "") @Size(max = 80) String search,
            @RequestParam(required = false) AccountStatus status, @RequestParam(required = false) @Positive Long roleId,
            @RequestParam(required = false) @Positive Long warehouseId, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ok(service.list(search, status, roleId == null ? 0 : roleId, warehouseId == null ? 0 : warehouseId, page, size));
    }

    @PostMapping
    ResponseEntity<ApiResponse<UserDetails>> create(@Valid @RequestBody CreateUser request) {
        var user = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/users/" + user.account().id())).body(ok(user));
    }

    @GetMapping("/{id}")
    ApiResponse<UserDetails> get(@PathVariable @Positive long id) { return ok(service.get(id)); }

    @PutMapping("/{id}")
    ApiResponse<UserDetails> update(@PathVariable @Positive long id, @Valid @RequestBody UpdateUser request) {
        return ok(service.update(id, request));
    }

    @PatchMapping("/{id}/status")
    ApiResponse<UserDetails> status(@PathVariable @Positive long id, @Valid @RequestBody ChangeStatus request) {
        return ok(service.status(id, request.status()));
    }

    @PutMapping("/{id}/roles")
    ApiResponse<UserDetails> roles(@PathVariable @Positive long id, @Valid @RequestBody ReplaceRoles request) {
        return ok(service.roles(id, request.roleIds()));
    }

    @GetMapping("/{id}/warehouses")
    ApiResponse<List<WarehouseAssignment>> warehouses(@PathVariable @Positive long id) {
        return ok(service.warehouseAssignments(id));
    }

    @PutMapping("/{id}/warehouses")
    ApiResponse<List<WarehouseAssignment>> replaceWarehouses(@PathVariable @Positive long id,
            @Valid @RequestBody ReplaceWarehouses request) {
        return ok(service.replaceWarehouses(id, request.warehouseIds()));
    }

    @PostMapping("/{id}/reset-password")
    ApiResponse<Void> reset(@PathVariable @Positive long id, @RequestBody ResetPassword request) {
        service.resetPassword(id, request.newPassword());
        return ApiResponse.success("Password reset", null);
    }

    @PostMapping("/{id}/unlock")
    ApiResponse<UserDetails> unlock(@PathVariable @Positive long id) { return ok(service.unlock(id)); }

    private <T> ApiResponse<T> ok(T value) { return ApiResponse.success("Success", value); }
}
