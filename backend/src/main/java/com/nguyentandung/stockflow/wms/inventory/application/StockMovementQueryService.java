package com.nguyentandung.stockflow.wms.inventory.application;

import static com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.*;
import static com.nguyentandung.stockflow.wms.inventory.application.StockMovementQueryModels.*;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryQueryRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockMovementQueryRepository;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentType;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class StockMovementQueryService {
    private static final Map<DocumentType, String> SOURCE_GRANTS = Map.of(
            DocumentType.PURCHASE_ORDER, "PURCHASE_ORDER_READ",
            DocumentType.GOODS_RECEIPT, "GOODS_RECEIPT_READ",
            DocumentType.SALES_ORDER, "SALES_ORDER_READ",
            DocumentType.GOODS_ISSUE, "GOODS_ISSUE_READ",
            DocumentType.STOCK_TRANSFER, "STOCK_TRANSFER_READ",
            DocumentType.STOCK_ADJUSTMENT, "STOCK_ADJUSTMENT_READ");

    private final WarehouseAccessService access;
    private final StockMovementQueryRepository movements;
    private final InventoryQueryRepository inventory;

    StockMovementQueryService(WarehouseAccessService access, StockMovementQueryRepository movements,
                              InventoryQueryRepository inventory) {
        this.access = access;
        this.movements = movements;
        this.inventory = inventory;
    }

    @PreAuthorize("hasAuthority('INVENTORY_READ')")
    public InventoryPage<View> list(Filter filter, Paging paging) {
        validate(filter);
        boolean ascending = switch (paging.sort()) {
            case "postedAt,asc" -> true;
            case "postedAt,desc" -> false;
            default -> throw bad("Unsupported movement sort");
        };
        var grants = grants();
        List<String> sources = sourceTypes(grants);
        if ((filter.sourceType() != null && !sources.contains(filter.sourceType().name()))
                || (filter.postingKey() != null && sources.isEmpty())) {
            throw new AccessDeniedException("Source access denied");
        }
        var scope = access.currentScope().warehouseIds();
        if (filter.warehouseId() != null && !scope.contains(filter.warehouseId())) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        if (filter.locationId() != null) {
            long owner = inventory.locationWarehouse(filter.locationId(), scope)
                    .orElseThrow(() -> new ResourceNotFoundException("Location not found"));
            if (filter.warehouseId() != null && owner != filter.warehouseId()) {
                throw bad("Location does not belong to the selected warehouse");
            }
        }
        if (filter.productId() != null && filter.batchId() != null) {
            var product = movements.historicalBatchProduct(filter.batchId(), scope)
                    .orElseThrow(() -> new ResourceNotFoundException("Historical batch not found"));
            if (!filter.productId().equals(product)) {
                throw bad("Batch does not belong to the selected product");
            }
        }
        return movements.list(scope, sqlSources(sources), reservationTrace(grants), filter, paging, ascending);
    }

    @PreAuthorize("hasAuthority('INVENTORY_READ')")
    public View detail(long id) {
        var grants = grants();
        return movements.detail(id, access.currentScope().warehouseIds(), sqlSources(sourceTypes(grants)),
                reservationTrace(grants)).orElseThrow(() -> new ResourceNotFoundException("Movement not found"));
    }

    /** The caller must supply a verified complete opening for the unbounded ledger, or null if unavailable. */
    @PreAuthorize("hasAuthority('INVENTORY_READ') and hasAuthority('INVENTORY_RESERVE')")
    public Reconciliation reconcile(long warehouse, long product, BigDecimal verifiedOpening) {
        access.requireAccess(warehouse);
        if (verifiedOpening != null && (verifiedOpening.signum() < 0 || verifiedOpening.scale() > 6)) {
            throw bad("Invalid verified opening quantity");
        }
        inventory.product(product).orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        var t = movements.totals(warehouse, product);
        BigDecimal expected = verifiedOpening == null || t.movementsWithoutEvidence() > 0
                ? null : verifiedOpening.add(t.ledgerNet());
        boolean mismatch = t.inconsistentReservationBalances() > 0
                || (t.valuationQuantity() != null && t.valuationQuantity().compareTo(t.physical()) != 0)
                || (expected != null && expected.compareTo(t.physical()) != 0);
        boolean insufficient = expected == null || (t.valuationQuantity() == null && t.physical().signum() != 0);
        var status = mismatch ? ReconciliationStatus.DISCREPANCY
                : insufficient ? ReconciliationStatus.INSUFFICIENT_HISTORY : ReconciliationStatus.RECONCILED;
        return new Reconciliation(status, t.physical(), t.ledgerNet(), expected, t.reserved(), t.activeReservations(),
                t.valuationQuantity(), t.inconsistentReservationBalances(), t.movementsWithoutEvidence());
    }

    private static void validate(Filter filter) {
        if ((filter.postedFrom() == null) != (filter.postedBefore() == null)) {
            throw bad("Supply both movement timestamp bounds");
        }
        if (filter.postedFrom() != null) {
            var span = Duration.between(filter.postedFrom(), filter.postedBefore());
            if (span.isNegative() || span.isZero() || span.compareTo(Duration.ofDays(366)) > 0
                    || filter.postedFrom().getNano() % 1_000 != 0 || filter.postedBefore().getNano() % 1_000 != 0) {
                throw bad("Invalid movement timestamp range");
            }
        }
        if ((filter.sourceId() != null && filter.sourceType() == null)
                || (filter.sourceLineId() != null && filter.sourceId() == null)) {
            throw bad("Source reference requires its type and parent identity");
        }
    }

    private static List<String> grants() {
        return WarehouseAccessService.currentPrincipal().grants().permissions();
    }

    private static List<String> sourceTypes(List<String> grants) {
        return SOURCE_GRANTS.entrySet().stream().filter(entry -> grants.contains(entry.getValue()))
                .map(entry -> entry.getKey().name()).toList();
    }

    private static List<String> sqlSources(List<String> sources) {
        return sources.isEmpty() ? List.of("") : sources;
    }

    private static boolean reservationTrace(List<String> grants) {
        return grants.contains("GOODS_ISSUE_READ") && grants.contains("SALES_ORDER_READ") && grants.contains("INVENTORY_RESERVE");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
