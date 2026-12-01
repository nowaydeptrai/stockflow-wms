package com.nguyentandung.stockflow.wms.auth.application;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.nguyentandung.stockflow.wms.auth.domain.UserWarehouseAccessId;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserRepository;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserWarehouseAccessRepository;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@PreAuthorize("hasAuthority('WAREHOUSE_ACCESS_MANAGE') and hasAuthority('WAREHOUSE_ACCESS_GLOBAL')")
public class WarehouseAssignmentService {
    private final UserRepository users;
    private final UserWarehouseAccessRepository assignments;
    private final PermissionResolver permissions;
    private final SecurityAudit audit;

    WarehouseAssignmentService(UserRepository users, UserWarehouseAccessRepository assignments,
            PermissionResolver permissions, SecurityAudit audit) {
        this.users = users;
        this.assignments = assignments;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Transactional
    public void assign(long userId, long warehouseId) {
        long actorId = requireAdministrator(userId);
        if (users.lockById(userId).filter(user -> user.getDeletedAt() == null).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        assignments.lockWarehouses(List.of(warehouseId));
        if (!assignments.isActiveWarehouse(warehouseId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (assignments.assign(userId, warehouseId, actorId) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        audit.recordWarehouseAccess(actorId, userId, warehouseId, "AUTH_WAREHOUSE_ACCESS_ASSIGNED");
    }

    @Transactional
    public void remove(long userId, long warehouseId) {
        long actorId = requireAdministrator(userId);
        users.lockById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        assignments.lockWarehouses(List.of(warehouseId));
        if (assignments.remove(new UserWarehouseAccessId(userId, warehouseId)) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        audit.recordWarehouseAccess(actorId, userId, warehouseId, "AUTH_WAREHOUSE_ACCESS_REMOVED");
    }

    @Transactional
    public void replace(long userId, Set<Long> requested) {
        long actorId = requireAdministrator(userId);
        users.lockById(userId).filter(user -> user.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var existing = Set.copyOf(assignments.findAssignments(userId).stream().map(a -> a.getId().warehouseId()).toList());
        var affected = new HashSet<>(existing);
        affected.addAll(requested);
        if (!affected.isEmpty()) {
            assignments.lockWarehouses(affected);
        }
        var additions = new HashSet<>(requested);
        additions.removeAll(existing);
        if (!additions.isEmpty() && assignments.findActiveWarehouseIdsIn(additions).size() != additions.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Warehouse is unavailable");
        }
        for (long id : existing) {
            if (!requested.contains(id)) {
                assignments.remove(new UserWarehouseAccessId(userId, id));
                audit.recordWarehouseAccess(actorId, userId, id, "AUTH_WAREHOUSE_ACCESS_REMOVED");
            }
        }
        for (long id : additions) {
            if (assignments.assign(userId, id, actorId) == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            audit.recordWarehouseAccess(actorId, userId, id, "AUTH_WAREHOUSE_ACCESS_ASSIGNED");
        }
    }

    private long requireAdministrator(long targetUserId) {
        var principal = WarehouseAccessService.currentPrincipal();
        if (principal.userId() == targetUserId || permissions.resolveSession(principal)
                .filter(grants -> grants.hasGlobalWarehouseAccess()
                        && grants.permissions().contains("WAREHOUSE_ACCESS_MANAGE")).isEmpty()) {
            throw new AccessDeniedException("Warehouse assignment denied");
        }
        return principal.userId();
    }
}
