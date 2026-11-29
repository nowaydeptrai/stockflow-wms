package com.nguyentandung.stockflow.wms.auth.application;

import java.time.Instant;
import java.util.List;

import com.nguyentandung.stockflow.wms.auth.domain.AccountStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class AdminModels {
    private AdminModels() {}

    public record UserSummary(long id, String username, AccountStatus status, Instant lockedUntil) {}
    public record UserDetails(UserSummary account, List<RoleSummary> roles) {}
    public record UserPage(List<UserSummary> content, int page, int size, long totalElements) {}
    public record RoleSummary(long id, String code, String name) {}
    public record PermissionView(long id, String code, String name) {}
    public record RoleDetails(RoleSummary role, List<PermissionView> permissions) {}
    public record WarehouseAssignment(long warehouseId, long assignedBy, Instant assignedAt) {}

    public record CreateUser(@NotBlank @Size(max = 80) String username, String password,
            @NotNull AccountStatus status, @NotNull @Size(max = 200) List<@NotNull @Positive Long> roleIds,
            @NotNull @Size(max = 1000) List<@NotNull @Positive Long> warehouseIds) {
        @Override public String toString() { return "CreateUser[credentials redacted]"; }
    }
    public record UpdateUser(@NotBlank @Size(max = 80) String username) {}
    public record ChangeStatus(@NotNull AccountStatus status) {}
    public record ReplaceRoles(@NotNull @Size(max = 200) List<@NotNull @Positive Long> roleIds) {}
    public record ReplacePermissions(@NotNull @Size(max = 200) List<@NotNull @Positive Long> permissionIds) {}
    public record ReplaceWarehouses(@NotNull @Size(max = 1000) List<@NotNull @Positive Long> warehouseIds) {}
    public record ResetPassword(String newPassword) {
        @Override public String toString() { return "ResetPassword[credentials redacted]"; }
    }

}
