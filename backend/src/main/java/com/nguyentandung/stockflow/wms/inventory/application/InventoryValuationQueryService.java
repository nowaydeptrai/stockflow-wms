package com.nguyentandung.stockflow.wms.inventory.application;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.InventoryPage;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.Paging;
import com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryQueryRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryValuationQueryRepository;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@PreAuthorize("hasAuthority('INVENTORY_READ') and hasAuthority('INVENTORY_COST_READ')")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class InventoryValuationQueryService {
    private final WarehouseAccessService access;
    private final InventoryValuationQueryRepository valuations;
    private final InventoryQueryRepository inventory;

    InventoryValuationQueryService(WarehouseAccessService access, InventoryValuationQueryRepository valuations,
                                   InventoryQueryRepository inventory) {
        this.access = access;
        this.valuations = valuations;
        this.inventory = inventory;
    }

    public record View(long warehouseId, long productId, BigDecimal physicalQuantity,
                       BigDecimal inventoryValue, BigDecimal averageCost, String currency) {}

    public InventoryPage<View> list(Long warehouse, Long product, Paging paging) {
        var scope = access.currentScope().warehouseIds();
        if (warehouse != null && !scope.contains(warehouse)) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        if (scope.isEmpty()) {
            return new InventoryPage<>(List.of(), paging, 0);
        }
        return valuations.list(scope, warehouse, product, paging);
    }

    public record Reconciliation(BigDecimal physicalQuantity, BigDecimal valuationQuantity,
                                 BigDecimal inventoryValue, BigDecimal expectedQuantity, BigDecimal expectedValue,
                                 long movementsWithoutEvidence, Status status,
                                 boolean quantityDiscrepancy, boolean valueDiscrepancy) {}

    public enum Status { RECONCILED, DISCREPANCY, INSUFFICIENT_HISTORY }

    public record Opening(BigDecimal quantity, BigDecimal value) {
        public Opening {
            if (quantity == null || value == null || quantity.signum() < 0 || value.signum() < 0
                    || (quantity.signum() == 0 && value.signum() != 0)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid verified valuation opening");
            }
            MovingAverage.requireRange(quantity, 26, 6);
            MovingAverage.requireRange(value, 40, 12);
        }
    }

    /** Opening is independently verified in the pinned currency, preceding the entire ledger. Null means unknown. */
    public Reconciliation reconcile(long warehouse, long product, Opening opening) {
        access.requireAccess(warehouse);
        inventory.product(product).orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        var totals = valuations.totals(warehouse, product);
        boolean complete = opening != null && totals.movementsWithoutEvidence() == 0;
        BigDecimal expectedQuantity = complete ? opening.quantity().add(totals.ledgerQuantity()) : null;
        BigDecimal expectedValue = complete ? opening.value().add(totals.ledgerValue()) : null;
        boolean quantityDiscrepancy = (totals.valuationQuantity() != null
                && totals.valuationQuantity().compareTo(totals.physicalQuantity()) != 0)
                || (complete && expectedQuantity.compareTo(totals.physicalQuantity()) != 0);
        boolean valueDiscrepancy = complete && totals.inventoryValue() != null
                && expectedValue.compareTo(totals.inventoryValue()) != 0;
        Status status = quantityDiscrepancy || valueDiscrepancy ? Status.DISCREPANCY
                : !complete || totals.inventoryValue() == null ? Status.INSUFFICIENT_HISTORY : Status.RECONCILED;
        return new Reconciliation(totals.physicalQuantity(), totals.valuationQuantity(), totals.inventoryValue(),
                expectedQuantity, expectedValue, totals.movementsWithoutEvidence(), status,
                quantityDiscrepancy, valueDiscrepancy);
    }
}
