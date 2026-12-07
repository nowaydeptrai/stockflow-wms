package com.nguyentandung.stockflow.wms.auth.application;

import static com.nguyentandung.stockflow.wms.auth.application.AdminModels.*;
import static com.nguyentandung.stockflow.wms.auth.application.AdministrationPolicy.ADMIN;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.nguyentandung.stockflow.wms.auth.infrastructure.AdminRepository;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RoleAdministrationService {
    private final AdminRepository data;
    private final AdministrationPolicy policy;
    private final SecurityAudit audit;

    RoleAdministrationService(AdminRepository data, AdministrationPolicy policy, SecurityAudit audit) {
        this.data = data;
        this.policy = policy;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('ROLE_READ')")
    @Transactional(readOnly = true)
    public List<RoleSummary> list() {
        return data.roles();
    }

    @PreAuthorize("hasAuthority('ROLE_READ')")
    @Transactional(readOnly = true)
    public RoleDetails get(long roleId) {
        return new RoleDetails(role(roleId), data.rolePermissions(roleId));
    }

    @PreAuthorize("hasAuthority('PERMISSION_READ')")
    @Transactional(readOnly = true)
    public List<PermissionView> permissions() {
        return data.permissions();
    }

    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    @Transactional
    public RoleDetails replacePermissions(long roleId, List<Long> requested) {
        var actor = policy.begin("ROLE_MANAGE");
        var role = role(roleId);
        var ids = AdministrationPolicy.distinctIds(requested);
        var before = data.rolePermissions(roleId);
        if (ids.equals(before.stream().map(PermissionView::id).collect(Collectors.toSet()))) {
            return new RoleDetails(role, before);
        }
        if (ADMIN.equals(role.code())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "ADMIN permissions are protected");
        }
        if (actor.grants().roles().contains(role.code())) {
            throw new AccessDeniedException("Cannot modify an assigned role");
        }
        actor.requireDelegation(List.of(role.code()), before.stream().map(PermissionView::code).toList());
        var registry = data.permissions().stream().collect(Collectors.toMap(PermissionView::id, Function.identity()));
        if (!registry.keySet().containsAll(ids)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var requestedCodes = ids.stream().map(id -> registry.get(id).code()).toList();
        if (requestedCodes.contains(AuthorizationGrants.GLOBAL_WAREHOUSE_ACCESS)) {
            throw new AccessDeniedException("Global warehouse authority is protected");
        }
        if (requestedCodes.contains(AuthorizationGrants.ADJUSTMENT_COST_WRITE)) {
            throw new AccessDeniedException("Adjustment cost authority is reserved for ADMIN");
        }
        actor.requireDelegation(Set.of(), requestedCodes);
        data.replacePermissions(roleId, ids);
        var after = data.rolePermissions(roleId);
        audit.recordAdministration(actor.id(), "ROLE_PERMISSIONS_CHANGED", "ROLE", Long.toString(roleId),
                Map.of("permissionCodes", before.stream().map(PermissionView::code).toList()),
                Map.of("permissionCodes", after.stream().map(PermissionView::code).toList()));
        return new RoleDetails(role, after);
    }

    private RoleSummary role(long id) {
        return data.role(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
