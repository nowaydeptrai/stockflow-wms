package com.nguyentandung.stockflow.wms.purchasing.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.purchasing.infrastructure.PurchaseOrderDraftStore;
import com.nguyentandung.stockflow.wms.receiving.infrastructure.GoodsReceiptStore;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PurchaseFulfillmentService {
    private static final BigDecimal ZERO_QUANTITY = BigDecimal.ZERO.setScale(6);
    private static final BigDecimal ZERO_VALUE = BigDecimal.ZERO.setScale(12);
    private final WarehouseAccessService access;
    private final PurchaseOrderDraftStore orders;
    private final GoodsReceiptStore receipts;

    PurchaseFulfillmentService(WarehouseAccessService access, PurchaseOrderDraftStore orders, GoodsReceiptStore receipts) {
        this.access = access;
        this.orders = orders;
        this.receipts = receipts;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record View(long purchaseOrderId, DocumentStatus orderStatus, String fulfillmentStatus,
                       String evidenceStatus, List<Line> lines, Financial financial, Trace trace) {
        @Override
        public String toString() { return "PurchaseFulfillment[id=" + purchaseOrderId + "]"; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Line(long purchaseOrderLineId, long baseUnitId, BigDecimal orderedBaseQuantity,
                       BigDecimal verifiedPostedBaseQuantity, BigDecimal outstandingBaseQuantity) {}

    public record Financial(String currency, BigDecimal verifiedAcquisitionValue, String evidenceStatus) {
        @Override
        public String toString() { return "PurchaseFulfillmentFinancial"; }
    }

    public record Trace(List<TraceLine> content, int page, int size, long totalElements) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TraceLine(Long purchaseOrderLineId, long receiptId, Long receiptLineId, Long movementId,
                            BigDecimal receiptBaseQuantity, String evidenceStatus, String financialEvidenceStatus,
                            BigDecimal verifiedAppliedValue) {
        @Override
        public String toString() { return "PurchaseFulfillmentTrace[receiptId=" + receiptId + "]"; }
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public View get(long id, Long receiptId, int page, int size) {
        var scope = access.currentScope().warehouseIds();
        if (scope.isEmpty()) {
            throw missing();
        }
        boolean financial = has("PURCHASE_COST_READ");
        var order = orders.header(id, scope, false, financial).orElseThrow(PurchaseFulfillmentService::missing);
        boolean receiptRead = has("GOODS_RECEIPT_READ");
        if (receiptId != null && !receiptRead) {
            throw new AccessDeniedException("Goods receipt trace access denied");
        }

        var source = orders.lines(id, false);
        var history = receipts.reconcile(id, financial);
        var totals = history.stream().filter(row -> row.source() != null)
                .collect(Collectors.toMap(GoodsReceiptStore.Reconciled::source, Function.identity()));
        long problems = history.stream().mapToLong(GoodsReceiptStore.Reconciled::quantityProblems).sum();
        boolean legacy = history.stream().anyMatch(row -> row.legacy() > 0);
        boolean inconsistent = !source.stream().map(PurchaseOrderModels.Line::id).collect(Collectors.toSet())
                .containsAll(totals.keySet());
        boolean any = false;
        boolean full = !source.isEmpty();
        for (var line : source) {
            var received = received(totals.get(line.id()));
            any |= received.signum() > 0;
            full &= received.compareTo(line.baseQuantity()) == 0;
            inconsistent |= received.signum() < 0 || received.compareTo(line.baseQuantity()) > 0;
        }
        if (problems == 0) {
            inconsistent |= (order.status() == DocumentStatus.COMPLETED) != full
                    || (any && order.status() != DocumentStatus.COMPLETED && order.status() != DocumentStatus.CONFIRMED)
                    || (source.isEmpty() && (order.status() == DocumentStatus.CONFIRMED
                        || order.status() == DocumentStatus.COMPLETED));
        }
        boolean complete = problems == 0 && !inconsistent;
        String status = complete ? "VERIFIED" : !receiptRead ? "INCOMPLETE"
                : inconsistent ? "INCONSISTENT" : legacy ? "UNRESOLVED_LEGACY" : "INCOMPLETE";
        var lines = new ArrayList<Line>();
        for (var line : source) {
            var received = received(totals.get(line.id()));
            lines.add(new Line(line.id(), line.baseUnitId(), line.baseQuantity(), received,
                    complete ? line.baseQuantity().subtract(received) : null));
        }
        Financial values = financial ? financial(order.currency(), history, complete) : null;
        Trace trace = receiptRead ? trace(order, receiptId, page, size, financial) : null;
        return new View(id, order.status(), complete ? (full ? "FULL" : any ? "PARTIAL" : "UNRECEIVED") : null,
                status, lines, values, trace);
    }

    private Trace trace(PurchaseOrderModels.Header order, Long receipt, int page, int size, boolean financial) {
        var result = receipts.trace(order.id(), order.warehouseId(), receipt, page, size,
                has("INVENTORY_READ"), financial);
        return new Trace(result.rows().stream().map(row -> new TraceLine(row.source(), row.receipt(),
                row.receiptLine(), row.movement(), row.quantity(), row.quantityStatus(), row.financialStatus(),
                row.appliedValue())).toList(), page, size, result.totalElements());
    }

    private static Financial financial(String currency, List<GoodsReceiptStore.Reconciled> rows, boolean quantityComplete) {
        var value = rows.stream().map(GoodsReceiptStore.Reconciled::verifiedValue).reduce(ZERO_VALUE, BigDecimal::add);
        boolean verified = quantityComplete && rows.stream().noneMatch(row -> row.financialProblems() > 0);
        return new Financial(currency, value, verified ? "VERIFIED" : "INCOMPLETE");
    }

    private static BigDecimal received(GoodsReceiptStore.Reconciled row) {
        return row == null ? ZERO_QUANTITY : row.received();
    }

    private static boolean has(String permission) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(grant -> grant.getAuthority().equals(permission));
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Purchase order not found");
    }
}
