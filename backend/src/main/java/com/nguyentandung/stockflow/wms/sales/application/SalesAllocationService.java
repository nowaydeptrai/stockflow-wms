package com.nguyentandung.stockflow.wms.sales.application;

import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.inventory.application.ReservationService;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore.Allocation;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore.Coordinate;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore.Page;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesOrderDraftStore;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@PreAuthorize("hasAuthority('SALES_ORDER_READ') and hasAuthority('INVENTORY_RESERVE')")
public class SalesAllocationService {
    private final SalesOrderDraftStore orders;
    private final SalesAllocationStore allocations;
    private final WarehouseAccessService access;
    private final PermissionResolver permissions;
    private final ReservationService inventory;
    private final StockPostingRepository stockLocks;

    SalesAllocationService(SalesOrderDraftStore orders, SalesAllocationStore allocations,
                           WarehouseAccessService access, PermissionResolver permissions, ReservationService inventory,
                           StockPostingRepository stockLocks) {
        this.orders = orders;
        this.allocations = allocations;
        this.access = access;
        this.permissions = permissions;
        this.inventory = inventory;
        this.stockLocks = stockLocks;
    }

    public record Operation(UUID operationId, Allocation reservation) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(long id, Long line, int page, int size) {
        var order = order(id, false);
        if (line != null) {
            line(id, line);
        }
        return allocations.page(id, order.warehouseId(), line, page, size);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Operation create(long id, long lineId, long balanceId, BigDecimal quantity, UUID key) {
        var candidate = order(id, false);
        var source = line(id, lineId);
        var coordinate = allocations.coordinate(candidate.warehouseId(), balanceId).orElseThrow(SalesAllocationService::missing);
        if (coordinate.productId() != source.productId()) {
            throw missing();
        }
        orders.lockActorAndUnits(WarehouseAccessService.currentPrincipal().userId());
        long base = allocations.lockProduct(coordinate.productId());
        boolean activeCustomer = orders.lockCustomer(candidate.customerId());
        var locked = lockOrder(candidate, coordinate);
        requireCurrentAuthority(locked.warehouseId());
        var stable = line(id, lineId);
        if (!stable.equals(source)) {
            throw conflict("Sales order line changed during reservation admission");
        }
        var prior = allocations.evidence(key);
        if (prior.isPresent()) {
            var evidence = prior.get();
            var saved = allocations.allocation(id, locked.warehouseId(), evidence.reservationId())
                    .filter(row -> "CREATE".equals(evidence.action()) && row.salesOrderLineId() == lineId
                            && row.balanceId() == balanceId && row.baseQuantity().compareTo(quantity) == 0)
                    .orElseThrow(SalesAllocationService::operationConflict);
            return operation(key, saved, "ACTIVE");
        }
        confirmed(locked);
        if (!activeCustomer || base != stable.baseUnitId() || !orders.activeUnit(base)
                || !orders.activeUnit(stable.orderUnitId())) {
            throw new BusinessException("Sales order customer or units are ineligible");
        }
        if (allocations.hasUnverifiedDemand(id, locked.warehouseId(), lineId)) {
            throw conflict("Sales order allocation history requires reconciliation");
        }
        var result = inventory.create(new ReservationService.Create(key, owner(id, lineId, coordinate), quantity));
        requireCurrentAuthority(locked.warehouseId());
        var created = allocations.allocation(id, locked.warehouseId(), result.reservationId())
                .orElseThrow(SalesAllocationService::operationConflict);
        return operation(key, created, result.status());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Operation release(long id, long reservationId, UUID key) {
        var candidate = order(id, false);
        var row = allocations.allocation(id, candidate.warehouseId(), reservationId).orElseThrow(SalesAllocationService::missing);
        var coordinate = row.coordinate();
        orders.lockActor(WarehouseAccessService.currentPrincipal().userId());
        allocations.lockProduct(coordinate.productId());
        var locked = lockOrder(candidate, coordinate);
        requireCurrentAuthority(locked.warehouseId());
        var current = allocations.allocation(id, locked.warehouseId(), reservationId).orElseThrow(SalesAllocationService::missing);
        var prior = allocations.evidence(key);
        if (prior.isPresent()) {
            if (!"RELEASE".equals(prior.get().action()) || prior.get().reservationId() != reservationId) {
                throw operationConflict();
            }
            return operation(key, current, "RELEASED");
        }
        confirmed(locked);
        if (allocations.hasUnresolvedOpenIssue(id) || allocations.hasCompetingIssueClaim(reservationId, null)) {
            throw conflict("Open goods issue prevents reservation release");
        }
        var result = inventory.release(new ReservationService.Transition(key,
                owner(id, current.salesOrderLineId(), coordinate), reservationId, current.baseQuantity()));
        requireCurrentAuthority(locked.warehouseId());
        return operation(key, current, result.status());
    }

    private void requireCurrentAuthority(long warehouse) {
        var session = WarehouseAccessService.currentPrincipal();
        if (permissions.resolveSession(session)
                .filter(effective -> access.hasWarehouseGrants(session.userId(), effective, warehouse,
                        "SALES_ORDER_READ", "INVENTORY_RESERVE")).isEmpty()) {
            throw new AccessDeniedException("Reservation authority or warehouse access denied");
        }
    }

    private SalesOrderModels.Header lockOrder(SalesOrderModels.Header candidate, Coordinate coordinate) {
        if (coordinate.batchId() != null) {
            stockLocks.lockBatch(coordinate.batchId());
        }
        if (!orders.lockWarehouse(candidate.warehouseId())) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        access.requireAccess(candidate.warehouseId());
        allocations.lockLocation(coordinate.locationId());
        var locked = order(candidate.id(), true);
        if (locked.warehouseId() != candidate.warehouseId() || locked.customerId() != candidate.customerId()
                || !allocations.coordinate(locked.warehouseId(), coordinate.balanceId()).filter(coordinate::equals).isPresent()) {
            throw conflict("Sales order allocation ownership changed");
        }
        return locked;
    }

    private SalesOrderModels.Header order(long id, boolean lock) {
        var scope = access.currentScope().warehouseIds();
        if (scope.isEmpty()) {
            throw missing();
        }
        return orders.header(id, scope, lock, false).orElseThrow(SalesAllocationService::missing);
    }

    private SalesOrderModels.Line line(long order, long id) {
        return orders.lines(order, false).stream().filter(line -> line.id() == id).findFirst()
                .orElseThrow(SalesAllocationService::missing);
    }

    private static void confirmed(SalesOrderModels.Header order) {
        if (order.status() != DocumentStatus.CONFIRMED) {
            throw conflict("Sales order must be confirmed for allocation");
        }
    }

    private static ReservationService.Owner owner(long order, long line, Coordinate value) {
        return new ReservationService.Owner(value.warehouseId(), value.balanceId(), order, line);
    }

    private static Operation operation(UUID key, Allocation row, String status) {
        return new Operation(key, new Allocation(row.id(), row.salesOrderLineId(), row.balanceId(), row.warehouseId(),
                row.locationId(), row.productId(), row.batchId(), row.baseQuantity(), status));
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Sales allocation resource not found");
    }

    private static ResponseStatusException operationConflict() {
        return conflict("Reservation state or operation evidence conflicts");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
