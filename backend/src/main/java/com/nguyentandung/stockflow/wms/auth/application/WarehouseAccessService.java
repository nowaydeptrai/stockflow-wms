package com.nguyentandung.stockflow.wms.auth.application;

import java.util.Collection;
import java.util.HashSet;

import com.nguyentandung.stockflow.wms.auth.infrastructure.UserWarehouseAccessRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class WarehouseAccessService {
    private final UserWarehouseAccessRepository assignments;

    WarehouseAccessService(UserWarehouseAccessRepository assignments) {
        this.assignments = assignments;
    }

    public WarehouseScope currentScope() {
        var principal = currentPrincipal();
        return resolve(principal.userId(), principal.grants());
    }

    public WarehouseScope currentScope(AuthorizationGrants effective) {
        return resolve(currentPrincipal().userId(), effective);
    }

    public boolean canAccess(long warehouseId) {
        return currentScope().warehouseIds().contains(warehouseId);
    }

    public void requireAccess(long warehouseId) {
        if (!canAccess(warehouseId)) {
            throw new AccessDeniedException("Warehouse access denied");
        }
    }

    public void requireAll(Collection<Long> warehouseIds) {
        if (warehouseIds.isEmpty() || !new HashSet<>(currentScope().warehouseIds()).containsAll(warehouseIds)) {
            throw new AccessDeniedException("Warehouse access denied");
        }
    }

    public boolean hasWarehouseGrants(long userId, AuthorizationGrants grants, long warehouseId, String... required) {
        return grants.permissions().containsAll(java.util.List.of(required))
                && resolve(userId, grants).warehouseIds().contains(warehouseId);
    }

    WarehouseScope resolve(long userId, AuthorizationGrants grants) {
        boolean global = grants.hasGlobalWarehouseAccess();
        return new WarehouseScope(global, assignments.findActiveWarehouseIds(userId, global));
    }

    public static SessionPrincipal currentPrincipal() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof SessionPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal;
    }
}
