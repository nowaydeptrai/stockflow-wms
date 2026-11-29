package com.nguyentandung.stockflow.wms.auth.api;

import static com.nguyentandung.stockflow.wms.auth.application.AdminModels.*;

import java.util.List;

import com.nguyentandung.stockflow.wms.auth.application.RoleAdministrationService;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class RoleAdministrationController {
    private final RoleAdministrationService service;

    RoleAdministrationController(RoleAdministrationService service) {
        this.service = service;
    }

    @GetMapping("/roles")
    ApiResponse<List<RoleSummary>> list() { return ApiResponse.success("Success", service.list()); }

    @GetMapping("/roles/{id}")
    ApiResponse<RoleDetails> get(@PathVariable @Positive long id) {
        return ApiResponse.success("Success", service.get(id));
    }

    @GetMapping("/permissions")
    ApiResponse<List<PermissionView>> permissions() { return ApiResponse.success("Success", service.permissions()); }

    @PutMapping("/roles/{id}/permissions")
    ApiResponse<RoleDetails> replace(@PathVariable @Positive long id, @Valid @RequestBody ReplacePermissions request) {
        return ApiResponse.success("Success", service.replacePermissions(id, request.permissionIds()));
    }
}
