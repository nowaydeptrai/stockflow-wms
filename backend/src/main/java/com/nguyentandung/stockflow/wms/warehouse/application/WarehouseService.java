package com.nguyentandung.stockflow.wms.warehouse.application;

import static com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants.GLOBAL_WAREHOUSE_ACCESS;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;
import static com.nguyentandung.stockflow.wms.warehouse.application.WarehouseModels.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import com.nguyentandung.stockflow.wms.warehouse.infrastructure.WarehouseRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class WarehouseService {
    private static final String GLOBAL_MANAGE =
            "hasAuthority('WAREHOUSE_MANAGE') and hasAuthority('WAREHOUSE_ACCESS_GLOBAL')";
    private static final Set<String> SORT_FIELDS = Set.of("id", "code", "name");
    private static final Set<String> CODE_CONSTRAINTS = Set.of("uq_warehouses_1", "uq_warehouses_canonical_code");

    private final WarehouseRepository warehouses;
    private final EntityManager entities;
    private final SecurityAudit audit;

    WarehouseService(WarehouseRepository warehouses, EntityManager entities, SecurityAudit audit) {
        this.warehouses = warehouses;
        this.entities = entities;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WarehousePage list(String search, String status, int page, int size, String order) {
        var principal = WarehouseAccessService.currentPrincipal();
        MasterStatus filter = statusFilter(status);
        var result = warehouses.search(principal.userId(), principal.grants().permissions().contains(GLOBAL_WAREHOUSE_ACCESS),
                ACTIVE, filter, searchPattern(search), PageRequest.of(page, size, sort(order)));
        return new WarehousePage(result.map(WarehouseService::view).getContent(), page, size,
                result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
    public WarehouseView get(long id) {
        return view(visible(id));
    }

    @PreAuthorize(GLOBAL_MANAGE)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WarehouseView create(CreateWarehouse request) {
        var warehouse = new Warehouse(request.code(), request.name());
        warehouse.setAddress(request.address());
        return save(warehouse, "WAREHOUSE_CREATED", Map.of(), request.address() != null);
    }

    @PreAuthorize("hasAuthority('WAREHOUSE_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WarehouseView update(long id, UpdateWarehouse request) {
        // Denied IDs must not take a warehouse lock. Recheck access after waiting on a permitted row.
        requireVisible(id);
        lockAuditActor();
        var warehouse = lock(id);
        requireVisible(id);
        checkVersion(warehouse.getVersion(), request.version());
        boolean addressChanged = !Objects.equals(warehouse.getAddress(), request.address());
        if (warehouse.getName().equals(request.name()) && !addressChanged) {
            return view(warehouse);
        }
        var before = snapshot(warehouse);
        warehouse.setName(request.name());
        warehouse.setAddress(request.address());
        return save(warehouse, "WAREHOUSE_UPDATED", before, addressChanged);
    }

    @PreAuthorize(GLOBAL_MANAGE)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WarehouseView changeStatus(long id, ChangeStatus request) {
        lockAuditActor();
        var warehouse = lock(id);
        checkVersion(warehouse.getVersion(), request.version());
        var requested = MasterStatus.valueOf(request.status());
        if (warehouse.getStatus() == requested) {
            return view(warehouse);
        }
        if (requested != ACTIVE && warehouses.hasDeactivationBlockers(id)) {
            throw new ResponseStatusException(CONFLICT, "Warehouse has stock, active reservations or open documents");
        }
        var before = snapshot(warehouse);
        warehouse.setStatus(requested);
        return save(warehouse, requested == ACTIVE ? "WAREHOUSE_ACTIVATED" : "WAREHOUSE_DEACTIVATED", before, false);
    }

    void requireVisible(long id) {
        var principal = WarehouseAccessService.currentPrincipal();
        if (!warehouses.existsVisible(id, principal.userId(),
                principal.grants().permissions().contains(GLOBAL_WAREHOUSE_ACCESS), ACTIVE)) {
            throw new ResourceNotFoundException("Warehouse not found");
        }
    }

    private Warehouse visible(long id) {
        var principal = WarehouseAccessService.currentPrincipal();
        return warehouses.findVisible(id, principal.userId(),
                principal.grants().permissions().contains(GLOBAL_WAREHOUSE_ACCESS), ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));
    }

    void lockAuditActor() {
        // Assignment writers can hold a user row while waiting on this warehouse.
        entities.find(User.class, WarehouseAccessService.currentPrincipal().userId(), LockModeType.PESSIMISTIC_READ);
    }

    Warehouse lock(long id) {
        return warehouses.findForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));
    }

    static void checkVersion(long actual, BigDecimal version) {
        if (version == null || version.compareTo(BigDecimal.valueOf(actual)) != 0) {
            throw new ResponseStatusException(CONFLICT, "Version is stale");
        }
    }

    private WarehouseView save(Warehouse warehouse, String action, Map<String, ?> before, boolean addressChanged) {
        long actorId = WarehouseAccessService.currentPrincipal().userId();
        var actor = entities.getReference(User.class, actorId);
        if (warehouse.getId() == null) {
            warehouse.setCreatedBy(actor);
        }
        warehouse.setUpdatedBy(actor);
        try {
            warehouses.saveAndFlush(warehouse);
        } catch (OptimisticLockingFailureException ex) {
            throw new ResponseStatusException(CONFLICT, "Version is stale", ex);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException constraint
                    && constraint.getConstraintName() != null && CODE_CONSTRAINTS.contains(constraint.getConstraintName())) {
                throw new ResponseStatusException(CONFLICT, "Warehouse code already exists", ex);
            }
            throw ex;
        }
        var after = new java.util.HashMap<>(snapshot(warehouse));
        after.put("addressChanged", addressChanged);
        audit.recordAdministration(actorId, action, "WAREHOUSE", Long.toString(warehouse.getId()), before, after);
        return view(warehouse);
    }

    private static WarehouseView view(Warehouse warehouse) {
        return new WarehouseView(warehouse.getId(), warehouse.getCode(), warehouse.getName(), warehouse.getAddress(),
                warehouse.getStatus(), warehouse.getVersion(), warehouse.getCreatedAt(), warehouse.getUpdatedAt());
    }

    private static Map<String, Object> snapshot(Warehouse warehouse) {
        return Map.of("code", warehouse.getCode(), "name", warehouse.getName(), "status", warehouse.getStatus().name(),
                "version", warehouse.getVersion(), "hasAddress", warehouse.getAddress() != null);
    }

    static MasterStatus statusFilter(String status) {
        return switch (status) {
            case "ACTIVE" -> ACTIVE;
            case "INACTIVE" -> MasterStatus.INACTIVE;
            case "ALL" -> null;
            default -> throw new ResponseStatusException(BAD_REQUEST, "Unsupported warehouse or location status");
        };
    }

    static String searchPattern(String search) {
        return "%" + search.strip().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    static Sort sort(String order) {
        String[] parts = order.split(",", -1);
        if (parts.length != 2 || !SORT_FIELDS.contains(parts[0])
                || !("asc".equals(parts[1]) || "desc".equals(parts[1]))) {
            throw new ResponseStatusException(BAD_REQUEST, "Unsupported warehouse or location sort");
        }
        Sort result = Sort.by(Sort.Direction.fromString(parts[1]), parts[0]);
        return "id".equals(parts[0]) ? result : result.and(Sort.by("id"));
    }
}
