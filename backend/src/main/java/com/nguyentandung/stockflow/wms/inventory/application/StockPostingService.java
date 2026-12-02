package com.nguyentandung.stockflow.wms.inventory.application;

import static com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage.requireRange;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.application.QuantityConversionService;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.ProductRepository;
import com.nguyentandung.stockflow.wms.inventory.domain.BatchRules;
import com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.BatchRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository.Replay;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository.Source;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import com.nguyentandung.stockflow.wms.warehouse.infrastructure.LocationRepository;
import com.nguyentandung.stockflow.wms.warehouse.infrastructure.WarehouseRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StockPostingService {
    public record Command(long warehouseId, long documentId, long lineId, long enteredUnitId,
                          BigDecimal enteredQuantity) {
        public Command {
            if (warehouseId <= 0 || documentId <= 0 || lineId <= 0 || enteredUnitId <= 0
                    || enteredQuantity == null || enteredQuantity.signum() <= 0) {
                throw new BusinessException("Invalid posting command");
            }
            requireRange(enteredQuantity, 20, 6);
        }
    }

    public record Outcome(long movementId, BigDecimal signedQuantity) {}

    private final StockPostingRepository posting;
    private final ProductRepository products;
    private final BatchRepository batches;
    private final WarehouseRepository warehouses;
    private final LocationRepository locations;
    private final WarehouseAccessService access;
    private final QuantityConversionService conversions;
    private final SecurityAudit audit;
    private final EntityManager entities;
    private final ReservationService reservations;
    private final String currency;

    StockPostingService(StockPostingRepository posting, ProductRepository products, BatchRepository batches,
                        WarehouseRepository warehouses, LocationRepository locations, WarehouseAccessService access,
                        QuantityConversionService conversions, SecurityAudit audit, EntityManager entities,
                        ReservationService reservations,
                        @Value("${stockflow.inventory.currency:VND}") String currency) {
        this.posting = posting;
        this.products = products;
        this.batches = batches;
        this.warehouses = warehouses;
        this.locations = locations;
        this.access = access;
        this.conversions = conversions;
        this.audit = audit;
        this.entities = entities;
        this.reservations = reservations;
        this.currency = Currency.getInstance(currency).getCurrencyCode();
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_COMPLETE')")
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome receive(Command command) {
        return post(command, true, "GOODS_RECEIPT", "RECEIPT", null);
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_COMPLETE')")
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome issue(Command command) {
        return post(command, false, "GOODS_ISSUE", "ISSUE", null);
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_COMPLETE') and hasAuthority('INVENTORY_RESERVE') and hasAuthority('SALES_ORDER_READ')")
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome issueReserved(Command command, ReservationService.Transition reservation) {
        Objects.requireNonNull(reservation, "reservation");
        if (command.warehouseId() != reservation.owner().warehouseId()) {
            throw conflict("Posting and reservation warehouses differ");
        }
        return post(command, false, "GOODS_ISSUE", "ISSUE", reservation);
    }

    private Outcome post(Command command, boolean receipt, String refType, String movement,
                         ReservationService.Transition reservation) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly() || !posting.isReadCommitted()) {
            throw new IllegalStateException("Posting requires a writable READ COMMITTED caller transaction");
        }
        long warehouseId = command.warehouseId();
        access.requireAccess(warehouseId);
        Source candidate = source(receipt, command, false);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        posting.lockActor(actor);
        posting.lockUnits();
        var product = products.findForUpdate(candidate.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        entities.refresh(product);
        long productId = product.getId();
        boolean activePartner = candidate.partnerId() == null || posting.activePartner(receipt, candidate.partnerId());
        if (candidate.batchId() != null) {
            posting.lockBatch(candidate.batchId());
        }
        var warehouse = warehouses.findForUpdate(warehouseId)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));
        var location = locations.findForUpdate(warehouseId, candidate.locationId())
                .orElseThrow(() -> new ResourceNotFoundException("Location not found"));
        entities.refresh(warehouse);
        entities.refresh(location);
        access.requireAccess(warehouseId);
        if (warehouse.getStatus() != ACTIVE) {
            throw new BusinessException("Warehouse must be active");
        }
        var existingPool = posting.pool(warehouseId, productId);
        var salesLine = reservation == null ? null : reservations.lockSource(reservation.owner(), productId);
        Source current = source(receipt, command, true);
        if (candidate.productId() != current.productId() || candidate.locationId() != current.locationId()
                || !Objects.equals(candidate.batchId(), current.batchId())
                || !Objects.equals(candidate.partnerId(), current.partnerId())) {
            throw conflict("Source changed during posting admission");
        }
        if (reservation != null && (!Objects.equals(current.salesOrderId(), reservation.owner().salesOrderId())
                || !Objects.equals(current.salesOrderItemId(), reservation.owner().salesOrderItemId()))) {
            throw conflict("Posting source does not own the reservation");
        }
        String key = refType + ":" + command.documentId() + ":" + command.lineId() + ":" + movement;
        var recorded = posting.replay(key, refType, command.documentId(), command.lineId(), movement);
        if (recorded.isPresent()) {
            var outcome = replay(recorded.get(), current, command, refType, movement, receipt);
            if (reservation != null) {
                posting.balance(warehouseId, current.locationId(), productId, current.batchId())
                        .filter(row -> row.id() == reservation.owner().balanceId())
                        .orElseThrow(() -> conflict("Posting balance does not own the reservation"));
                reservations.verifyConsumptionReplay(reservation, outcome.movementId());
            } else if (reservations.reservedMovement(outcome.movementId())) {
                throw conflict("Posting identity belongs to a reservation-backed issue");
            }
            return outcome;
        }
        if (candidate.documentVersion() != current.documentVersion()
                || candidate.quantity().compareTo(current.quantity()) != 0
                || (receipt && candidate.unitCost().compareTo(current.unitCost()) != 0)) {
            throw conflict("Source version or posting inputs changed during admission");
        }
        if (!"CONFIRMED".equals(current.status())) {
            throw conflict("Posting requires a confirmed source");
        }
        if (salesLine != null && !"CONFIRMED".equals(salesLine.status())) {
            throw conflict("Reservation consumption requires a confirmed sales order");
        }
        if (product.getStatus() != ACTIVE || location.getStatus() != ACTIVE || !activePartner) {
            throw new BusinessException("Product, location and applicable partner must be active");
        }
        var batch = current.batchId() == null ? null : batches.findById(current.batchId())
                .orElseThrow(() -> new ResourceNotFoundException("Batch not found"));
        BatchRules.validateForProduct(product, batch);
        if (batch != null && batch.getExpiresOn() != null) {
            throw new BusinessException("Operational expiry policy is pending");
        }
        var conversion = conversions.convert(command.enteredUnitId(), product.getBaseUnit().getId(), productId,
                command.enteredQuantity());
        BigDecimal quantity = conversion.targetQuantity();
        if (current.quantity().compareTo(quantity) != 0) {
            throw new BusinessException("Converted quantity must match the approved source line");
        }
        BigDecimal warehousePhysical = posting.physical(warehouseId, productId);
        var pool = existingPool.orElseGet(() -> {
            if (warehousePhysical.signum() != 0) {
                throw conflict("Opening inventory valuation requires reconciliation");
            }
            if (!currency.equals(posting.pinCurrency(currency))) {
                throw conflict("Configured currency differs from the existing inventory currency");
            }
            posting.initializePool(warehouseId, productId, currency);
            return posting.pool(warehouseId, productId).orElseThrow();
        });
        if (!currency.equals(pool.currency()) || warehousePhysical.compareTo(pool.physicalQuantity()) != 0) {
            throw conflict("Inventory currency or quantity requires reconciliation");
        }

        var balance = posting.balance(warehouseId, current.locationId(), productId, current.batchId())
                .orElseGet(() -> {
                    if (!receipt) {
                        throw new BusinessException("Insufficient available stock");
                    }
                    posting.initializeBalance(warehouseId, current.locationId(), productId, current.batchId(), actor);
                    return posting.balance(warehouseId, current.locationId(), productId, current.batchId())
                            .orElseThrow();
                });
        BigDecimal signed = receipt ? quantity : quantity.negate();
        BigDecimal physical = balance.quantityOnHand().add(signed);
        BigDecimal reserved = reservation == null ? balance.quantityReserved()
                : reservations.reservedAfterConsumption(reservation, balance, quantity);
        if (reserved.signum() < 0 || physical.compareTo(reserved) < 0) {
            throw new BusinessException("Insufficient available stock");
        }
        requireRange(physical, 20, 6);
        var change = receipt
                ? MovingAverage.receipt(pool.physicalQuantity(), pool.inventoryValue(), quantity, current.unitCost())
                : MovingAverage.issue(pool.physicalQuantity(), pool.inventoryValue(), quantity);
        BigDecimal average = MovingAverage.average(change.quantity(), change.value());
        requireRange(average, 20, 6);
        posting.writeBalance(balance.id(), physical, reserved, average, actor);
        posting.writePool(warehouseId, productId, change);
        long movementId = posting.append(warehouseId, current, key, refType, command.documentId(), command.lineId(),
                movement, signed, change.ledgerCost(), actor);
        posting.appendEvidence(movementId, conversion, currency, change.delta());
        if (reservation != null) {
            reservations.finishConsumption(reservation, movementId, actor, productId, current.locationId(), current.batchId());
        }
        Map<String, Object> after = new HashMap<>(Map.of("physicalQuantity", physical, "postingKey", key,
                "warehouseId", warehouseId, "productId", productId, "locationId", current.locationId(),
                "movementType", movement));
        if (current.batchId() != null) {
            after.put("batchId", current.batchId());
        }
        audit.recordAdministration(actor, "STOCK_POSTED", "STOCK_MOVEMENT", Long.toString(movementId),
                Map.of("physicalQuantity", balance.quantityOnHand()), after);
        return new Outcome(movementId, signed);
    }

    private Source source(boolean receipt, Command command, boolean lock) {
        return posting.source(receipt, command.documentId(), command.lineId(), command.warehouseId(), lock)
                .orElseThrow(() -> new ResourceNotFoundException("Posting source line not found"));
    }

    private Outcome replay(Replay history, Source source, Command command, String refType, String movement,
                           boolean receipt) {
        access.requireAccess(history.warehouseId());
        if (history.warehouseId() != command.warehouseId() || history.locationId() != source.locationId()
                || history.productId() != source.productId() || !Objects.equals(history.batchId(), source.batchId())
                || !refType.equals(history.refType()) || !movement.equals(history.movementType())
                || history.refId() != command.documentId() || history.refLineId() != command.lineId()
                || history.quantity().abs().compareTo(source.quantity()) != 0
                || history.originalQuantity() == null || history.originalQuantity().compareTo(command.enteredQuantity()) != 0
                || !Objects.equals(history.originalUnitId(), command.enteredUnitId())
                || (receipt && history.unitCost().compareTo(source.unitCost()) != 0)) {
            throw conflict("Posting identity already has different or incomplete evidence");
        }
        return new Outcome(history.movementId(), history.quantity());
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
