package com.nguyentandung.stockflow.wms.warehouse.application;

import static com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants.GLOBAL_WAREHOUSE_ACCESS;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;
import static com.nguyentandung.stockflow.wms.warehouse.application.LocationModels.*;
import static com.nguyentandung.stockflow.wms.warehouse.application.WarehouseService.*;
import static org.springframework.http.HttpStatus.CONFLICT;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseModels.ChangeStatus;
import com.nguyentandung.stockflow.wms.warehouse.domain.Location;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import com.nguyentandung.stockflow.wms.warehouse.infrastructure.LocationRepository;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class LocationService {
    private static final Set<String> CODE_CONSTRAINTS = Set.of("uq_locations_1", "uq_locations_canonical_code");
    private final LocationRepository locations;
    private final WarehouseService warehouses;
    private final EntityManager entities;
    private final SecurityAudit audit;

    LocationService(LocationRepository locations, WarehouseService warehouses, EntityManager entities, SecurityAudit audit) {
        this.locations = locations;
        this.warehouses = warehouses;
        this.entities = entities;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('LOCATION_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LocationPage list(long warehouseId, String search, String status, int page, int size, String order) {
        warehouses.requireVisible(warehouseId);
        var principal = WarehouseAccessService.currentPrincipal();
        var result = locations.search(warehouseId, principal.userId(),
                principal.grants().permissions().contains(GLOBAL_WAREHOUSE_ACCESS), ACTIVE, statusFilter(status),
                searchPattern(search), PageRequest.of(page, size, sort(order)));
        return new LocationPage(result.map(LocationService::view).getContent(), page, size, result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('LOCATION_READ')")
    public LocationView get(long warehouseId, long id) {
        var principal = WarehouseAccessService.currentPrincipal();
        return view(locations.findVisible(warehouseId, id, principal.userId(),
                principal.grants().permissions().contains(GLOBAL_WAREHOUSE_ACCESS), ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Location not found")));
    }

    @PreAuthorize("hasAuthority('LOCATION_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LocationView create(long warehouseId, CreateLocation request) {
        var warehouse = lockWarehouse(warehouseId);
        requireActive(warehouse);
        return save(new Location(warehouse, request.code(), request.name()), "LOCATION_CREATED", Map.of());
    }

    @PreAuthorize("hasAuthority('LOCATION_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LocationView update(long warehouseId, long id, UpdateLocation request) {
        var warehouse = lockWarehouse(warehouseId);
        var location = lockLocation(warehouseId, id);
        requireActive(warehouse);
        checkVersion(location.getVersion(), request.version());
        if (location.getName().equals(request.name())) {
            return view(location);
        }
        var before = snapshot(location);
        location.setName(request.name());
        return save(location, "LOCATION_UPDATED", before);
    }

    @PreAuthorize("hasAuthority('LOCATION_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LocationView changeStatus(long warehouseId, long id, ChangeStatus request) {
        var warehouse = lockWarehouse(warehouseId);
        var location = lockLocation(warehouseId, id);
        requireActive(warehouse);
        checkVersion(location.getVersion(), request.version());
        var status = MasterStatus.valueOf(request.status());
        if (location.getStatus() == status) {
            return view(location);
        }
        if (status != ACTIVE && locations.hasDeactivationBlockers(id)) {
            throw new ResponseStatusException(CONFLICT, "Location has stock, active reservations or open document lines");
        }
        var before = snapshot(location);
        location.setStatus(status);
        return save(location, status == ACTIVE ? "LOCATION_ACTIVATED" : "LOCATION_DEACTIVATED", before);
    }

    private Warehouse lockWarehouse(long id) {
        warehouses.requireVisible(id);
        warehouses.lockAuditActor();
        var warehouse = warehouses.lock(id);
        warehouses.requireVisible(id);
        return warehouse;
    }

    private Location lockLocation(long warehouseId, long id) {
        return locations.findForUpdate(warehouseId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Location not found"));
    }

    private static void requireActive(Warehouse warehouse) {
        if (warehouse.getStatus() != ACTIVE) {
            throw new ResponseStatusException(CONFLICT, "Warehouse is inactive");
        }
    }

    private LocationView save(Location location, String action, Map<String, ?> before) {
        long actorId = WarehouseAccessService.currentPrincipal().userId();
        var actor = entities.getReference(User.class, actorId);
        if (location.getId() == null) {
            location.setCreatedBy(actor);
        }
        location.setUpdatedBy(actor);
        try {
            locations.saveAndFlush(location);
        } catch (OptimisticLockingFailureException ex) {
            throw new ResponseStatusException(CONFLICT, "Version is stale", ex);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException constraint
                    && constraint.getConstraintName() != null && CODE_CONSTRAINTS.contains(constraint.getConstraintName())) {
                throw new ResponseStatusException(CONFLICT, "Location code already exists in warehouse", ex);
            }
            throw ex;
        }
        audit.recordAdministration(actorId, action, "LOCATION", Long.toString(location.getId()), before, snapshot(location));
        return view(location);
    }

    private static LocationView view(Location location) {
        return new LocationView(location.getId(), location.getWarehouse().getId(), location.getCode(),
                location.getName(), location.getStatus(), location.getVersion(), location.getCreatedAt(), location.getUpdatedAt());
    }

    private static Map<String, Object> snapshot(Location location) {
        return Map.of("warehouseId", location.getWarehouse().getId(), "code", location.getCode(),
                "name", location.getName(), "status", location.getStatus().name(), "version", location.getVersion());
    }
}
