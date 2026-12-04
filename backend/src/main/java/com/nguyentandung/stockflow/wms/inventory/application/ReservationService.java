package com.nguyentandung.stockflow.wms.inventory.application;

import static com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage.requireRange;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.ProductRepository;
import com.nguyentandung.stockflow.wms.inventory.domain.BatchRules;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.BatchRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.ReservationTransactionRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.ReservationTransactionRepository.Reservation;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.ReservationTransactionRepository.Reconciliation;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository.Balance;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import com.nguyentandung.stockflow.wms.warehouse.infrastructure.LocationRepository;
import com.nguyentandung.stockflow.wms.warehouse.infrastructure.WarehouseRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReservationService {
    public record Owner(long warehouseId, long balanceId, long salesOrderId, long salesOrderItemId) {
        public Owner {
            if (warehouseId <= 0 || balanceId <= 0 || salesOrderId <= 0 || salesOrderItemId <= 0) {
                throw new BusinessException("Invalid reservation owner");
            }
        }
    }

    public record Create(UUID operationId, Owner owner, BigDecimal quantity) {
        public Create { validate(operationId, owner, quantity); }
    }

    public record Transition(UUID operationId, Owner owner, long reservationId, BigDecimal quantity) {
        public Transition {
            validate(operationId, owner, quantity);
            if (reservationId <= 0) {
                throw new BusinessException("Invalid reservation ID");
            }
        }
    }

    public record Outcome(long reservationId, BigDecimal quantity, String status) {
        public Outcome {
            quantity = quantity.setScale(6);
        }
    }

    private final ReservationTransactionRepository reservations;
    private final StockPostingRepository posting;
    private final ProductRepository products;
    private final BatchRepository batches;
    private final WarehouseRepository warehouses;
    private final LocationRepository locations;
    private final WarehouseAccessService access;
    private final EntityManager entities;
    private final SecurityAudit audit;

    ReservationService(ReservationTransactionRepository reservations, StockPostingRepository posting,
                       ProductRepository products, BatchRepository batches, WarehouseRepository warehouses,
                       LocationRepository locations, WarehouseAccessService access, EntityManager entities,
                       SecurityAudit audit) {
        this.reservations = reservations;
        this.posting = posting;
        this.products = products;
        this.batches = batches;
        this.warehouses = warehouses;
        this.locations = locations;
        this.access = access;
        this.entities = entities;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('INVENTORY_RESERVE') and hasAuthority('SALES_ORDER_READ')")
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome create(Create command) {
        return change(command.owner(), command.operationId(), null, command.quantity());
    }

    @PreAuthorize("hasAuthority('INVENTORY_RESERVE') and hasAuthority('SALES_ORDER_READ')")
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome release(Transition command) {
        return change(command.owner(), command.operationId(), command.reservationId(), command.quantity());
    }

    @PreAuthorize("hasAuthority('INVENTORY_READ') and hasAuthority('INVENTORY_RESERVE')")
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Reconciliation reconcile(long warehouseId, long balanceId) {
        access.requireAccess(warehouseId);
        return reservationTotals(warehouseId, balanceId);
    }

    private Outcome change(Owner owner, UUID key, Long release, BigDecimal quantity) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly() || !posting.isReadCommitted()) {
            throw new IllegalStateException("Reservation requires a writable READ COMMITTED transaction");
        }
        access.requireAccess(owner.warehouseId());
        var coordinate = reservations.coordinate(owner.warehouseId(), owner.balanceId()).orElseThrow(ReservationService::missing);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        posting.lockActor(actor);
        var product = products.findForUpdate(coordinate.productId()).orElseThrow(ReservationService::missing);
        entities.refresh(product);
        if (coordinate.batchId() != null) {
            posting.lockBatch(coordinate.batchId());
        }
        warehouses.findForUpdate(owner.warehouseId()).orElseThrow(ReservationService::missing);
        var location = locations.findForUpdate(owner.warehouseId(), coordinate.locationId())
                .orElseThrow(ReservationService::missing);
        entities.refresh(location);
        access.requireAccess(owner.warehouseId());
        var line = lockSource(owner, coordinate.productId());
        var balance = posting.balance(owner.warehouseId(), coordinate.locationId(), coordinate.productId(),
                coordinate.batchId()).filter(row -> row.id() == owner.balanceId()).orElseThrow(ReservationService::missing);
        String action = release == null ? "CREATE" : "RELEASE";
        String status = release == null ? "ACTIVE" : "RELEASED";
        var previous = reservations.evidence(key);
        if (previous.isPresent()) {
            long id = previous.get().reservationId();
            if (!action.equals(previous.get().action()) || (release != null && id != release)) {
                throw conflict();
            }
            var row = reservations.reservation(id, owner.balanceId(), owner.salesOrderItemId())
                    .orElseThrow(ReservationService::conflict);
            if (row.quantity().compareTo(quantity) != 0) {
                throw conflict();
            }
            return new Outcome(id, row.quantity(), status);
        }
        requireReconciled(owner);
        long id;
        BigDecimal reserved;
        if (release == null) {
            if (product.getStatus() != ACTIVE || location.getStatus() != ACTIVE || !"CONFIRMED".equals(line.status())) {
                throw new BusinessException("Reservation requires active inventory and a confirmed sales order");
            }
            var batch = coordinate.batchId() == null ? null : batches.findById(coordinate.batchId())
                    .orElseThrow(ReservationService::missing);
            BatchRules.validateForProduct(product, batch);
            if (batch != null && batch.getExpiresOn() != null) {
                throw new BusinessException("Operational expiry policy is pending");
            }
            reserved = balance.quantityReserved().add(quantity);
            if (reserved.compareTo(balance.quantityOnHand()) > 0
                    || reservations.committedForLine(owner.salesOrderItemId()).add(quantity).compareTo(line.quantity()) > 0) {
                throw new BusinessException("Insufficient available stock or sales line quantity");
            }
            id = reservations.create(balance.id(), owner.salesOrderItemId(), coordinate.productId(), quantity, actor);
        } else {
            var row = locked(owner, release);
            requireWholeActive(row, quantity);
            reserved = balance.quantityReserved().subtract(quantity);
            id = row.id();
            reservations.transition(id, status, actor);
        }
        posting.writeReserved(balance.id(), reserved, actor);
        record(key, owner, id, action, status, quantity, actor, null, coordinate.productId(), coordinate.locationId(),
                coordinate.batchId());
        return new Outcome(id, quantity, status);
    }

    ReservationTransactionRepository.OrderLine lockSource(Owner owner, long product) {
        return reservations.lockSalesLine(owner.salesOrderId(), owner.salesOrderItemId())
                .filter(line -> line.productId() == product).orElseThrow(ReservationService::missing);
    }

    boolean reservedMovement(long movement) {
        return reservations.reservedMovement(movement);
    }

    void verifyConsumptionReplay(Transition cmd, long movement) {
        var evidence = reservations.evidence(cmd.operationId()).orElseThrow(ReservationService::conflict);
        if (!"CONSUME".equals(evidence.action()) || evidence.reservationId() != cmd.reservationId()
                || !Objects.equals(evidence.movementId(), movement)
                || locked(cmd.owner(), cmd.reservationId()).quantity().compareTo(cmd.quantity()) != 0) {
            throw conflict();
        }
    }

    BigDecimal reservedAfterConsumption(Transition cmd, Balance balance, BigDecimal quantity) {
        if (balance.id() != cmd.owner().balanceId() || quantity.compareTo(cmd.quantity()) != 0
                || reservations.evidence(cmd.operationId()).isPresent()) {
            throw conflict();
        }
        var row = locked(cmd.owner(), cmd.reservationId());
        requireWholeActive(row, quantity);
        if (row.timed()) {
            throw new BusinessException("Timed reservation consumption policy is pending");
        }
        requireReconciled(cmd.owner());
        return balance.quantityReserved().subtract(quantity);
    }

    void finishConsumption(Transition cmd, long movement, long actor, long product, long location, Long batch) {
        reservations.transition(cmd.reservationId(), "FULFILLED", actor);
        record(cmd.operationId(), cmd.owner(), cmd.reservationId(), "CONSUME", "FULFILLED", cmd.quantity(),
                actor, movement, product, location, batch);
    }

    private void record(UUID key, Owner owner, long id, String action, String status, BigDecimal quantity,
                        long actor, Long movement, long product, long location, Long batch) {
        reservations.record(key, id, action, actor, movement);
        var after = new HashMap<String, Object>(Map.of("operationId", key.toString(), "status", status,
                "warehouseId", owner.warehouseId(), "balanceId", owner.balanceId(), "salesOrderId", owner.salesOrderId(),
                "salesOrderItemId", owner.salesOrderItemId(), "quantity", quantity, "productId", product,
                "locationId", location, "remainingQuantity", "CREATE".equals(action) ? quantity : BigDecimal.ZERO));
        if (movement != null) { after.put("movementId", movement); }
        if (batch != null) { after.put("batchId", batch); }
        audit.recordAdministration(actor, "RESERVATION_" + action, "STOCK_RESERVATION", Long.toString(id),
                "CREATE".equals(action) ? Map.of() : Map.of("status", "ACTIVE", "remainingQuantity", quantity), after);
    }

    private Reservation locked(Owner owner, long id) {
        return reservations.reservation(id, owner.balanceId(), owner.salesOrderItemId()).orElseThrow(ReservationService::missing);
    }

    private Reconciliation reservationTotals(long warehouse, long balance) {
        return reservations.reconcile(warehouse, balance).orElseThrow(ReservationService::missing);
    }

    private void requireReconciled(Owner owner) {
        var totals = reservationTotals(owner.warehouseId(), owner.balanceId());
        if (totals.actual().compareTo(totals.expected()) != 0) {
            throw new BusinessException("Reservation balance requires reconciliation");
        }
    }

    private static void requireWholeActive(Reservation row, BigDecimal quantity) {
        if (!"ACTIVE".equals(row.status())) { throw conflict(); }
        if (row.quantity().compareTo(quantity) != 0) {
            throw new BusinessException("Reservation operation requires the whole remaining quantity");
        }
    }

    private static void validate(UUID operation, Owner owner, BigDecimal quantity) {
        if (operation == null || owner == null || quantity == null || quantity.signum() <= 0) {
            throw new BusinessException("Invalid reservation command");
        }
        requireRange(quantity, 20, 6);
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Reservation resource not found in the supplied context");
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Reservation state or operation evidence conflicts");
    }
}
