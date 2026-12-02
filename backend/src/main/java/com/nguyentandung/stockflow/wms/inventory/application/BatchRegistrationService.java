package com.nguyentandung.stockflow.wms.inventory.application;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.ProductRepository;
import com.nguyentandung.stockflow.wms.inventory.domain.Batch;
import com.nguyentandung.stockflow.wms.inventory.domain.BatchRules;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.BatchRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import com.nguyentandung.stockflow.wms.warehouse.infrastructure.WarehouseRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BatchRegistrationService {
    private final WarehouseAccessService access;
    private final ProductRepository products;
    private final BatchRepository batches;
    private final EntityManager entities;
    private final SecurityAudit audit;
    private final StockPostingRepository coordination;
    private final WarehouseRepository warehouses;

    BatchRegistrationService(WarehouseAccessService access, ProductRepository products, BatchRepository batches,
                             EntityManager entities, SecurityAudit audit, StockPostingRepository coordination,
                             WarehouseRepository warehouses) {
        this.access = access;
        this.products = products;
        this.batches = batches;
        this.entities = entities;
        this.audit = audit;
        this.coordination = coordination;
        this.warehouses = warehouses;
    }

    @PreAuthorize("hasAuthority('BATCH_MANAGE')")
    @Transactional
    public long preRegister(long warehouseId, long productId, String number, LocalDate manufacturedOn,
                            LocalDate expiresOn) {
        long id = resolveOrRegister(warehouseId, productId, number, manufacturedOn, expiresOn);
        var warehouse = warehouses.findForUpdate(warehouseId)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));
        entities.refresh(warehouse);
        access.requireAccess(warehouseId);
        return id;
    }

    /** Call before acquiring product, warehouse and document locks. */
    @PreAuthorize("hasAuthority('BATCH_MANAGE')")
    @Transactional(propagation = Propagation.MANDATORY)
    public long resolveOrRegister(long warehouseId, long productId, String number,
                                  LocalDate manufacturedOn, LocalDate expiresOn) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly() || !coordination.isReadCommitted()) {
            throw new IllegalStateException("Batch registration requires a writable READ COMMITTED transaction");
        }
        if (!BatchRules.validNumber(number) || !supportedDate(manufacturedOn) || !supportedDate(expiresOn)) {
            throw new BusinessException("Invalid batch number or date");
        }
        access.requireAccess(warehouseId);
        long actorId = WarehouseAccessService.currentPrincipal().userId();
        User actor = entities.find(User.class, actorId, LockModeType.PESSIMISTIC_READ);
        coordination.lockUnits();
        var product = products.findForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        entities.refresh(product);
        access.requireAccess(warehouseId);
        if (product.getStatus() != MasterStatus.ACTIVE || product.getDeletedAt() != null || !product.isTrackBatch()) {
            throw new BusinessException("Batch registration requires an active batch-tracked product");
        }
        BatchRules.validateDates(product, manufacturedOn, expiresOn);

        var existing = batches.findByProduct_IdAndBatchNumber(productId, number);
        if (existing.isPresent()) {
            Batch batch = existing.get();
            if (!Objects.equals(batch.getManufacturedOn(), manufacturedOn)
                    || !Objects.equals(batch.getExpiresOn(), expiresOn)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Batch already has different dates");
            }
            return batch.getId();
        }

        var batch = new Batch(product, number, manufacturedOn, expiresOn);
        batch.setCreatedBy(actor);
        batch.setUpdatedBy(actor);
        batches.save(batch);
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("productId", productId);
        metadata.put("warehouseContextId", warehouseId);
        metadata.put("batchNumber", number);
        metadata.put("manufacturedOn", Objects.toString(manufacturedOn, null));
        metadata.put("expiresOn", Objects.toString(expiresOn, null));
        audit.recordAdministration(actorId, "BATCH_REGISTERED", "BATCH", batch.getId().toString(), Map.of(), metadata);
        return batch.getId();
    }

    private static boolean supportedDate(LocalDate date) {
        return date == null || (date.getYear() >= 1 && date.getYear() <= 9999);
    }
}
