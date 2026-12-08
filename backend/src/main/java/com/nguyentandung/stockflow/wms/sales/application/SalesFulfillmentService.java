package com.nguyentandung.stockflow.wms.sales.application;

import com.nguyentandung.stockflow.wms.issuing.infrastructure.GoodsIssuePostingStore;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SalesFulfillmentService {
    public record Trace(long after, int limit) {}

    private static final String RESERVATIONS = """
            FROM stock_reservations r
            JOIN sales_order_items s ON s.id=r.sales_order_item_id
            JOIN stock_balances b ON b.id=r.stock_balance_id
            LEFT JOIN stock_reservation_operations c ON c.reservation_id=r.id AND c.action='CREATE'
            LEFT JOIN stock_reservation_operations t ON t.reservation_id=r.id AND t.action IN ('RELEASE','CONSUME')
            WHERE s.sales_order_id=:order
            """;
    private static final String ISSUES = """
            FROM (
                SELECT line.id FROM goods_issues header JOIN goods_issue_items line ON line.goods_issue_id=header.id
                WHERE header.sales_order_id=:order
                UNION SELECT line.id FROM goods_issue_items line WHERE line.sales_order_id=:order
            ) target
            JOIN goods_issue_items i ON i.id=target.id
            JOIN goods_issues g ON g.id=i.goods_issue_id
            LEFT JOIN goods_issue_posting_operations p ON p.issue_id=g.id
            LEFT JOIN stock_reservations r ON r.id=i.reservation_id
            LEFT JOIN stock_balances rb ON rb.id=r.stock_balance_id
            LEFT JOIN stock_reservation_operations op ON op.reservation_id=r.id AND op.action='CONSUME'
            LEFT JOIN stock_posting_evidence e ON e.movement_id=op.movement_id
            LEFT JOIN stock_movements m ON m.id=e.movement_id
            WHERE (g.sales_order_id=:order OR i.sales_order_id=:order)
            """;
    private static final String VERIFIED_ISSUE = """
            COALESCE(g.trusted_claims AND p.posted_version=g.version AND NOT i.live_claim
            AND g.sales_order_id=:order AND i.sales_order_id=:order
            AND i.warehouse_id=:warehouse AND m.warehouse_id=i.warehouse_id
            AND r.sales_order_item_id=i.sales_order_item_id AND r.product_id=i.product_id
            AND r.status='FULFILLED' AND r.quantity=i.quantity
            AND rb.warehouse_id=i.warehouse_id AND rb.product_id=i.product_id
            AND rb.location_id=i.location_id AND rb.batch_id IS NOT DISTINCT FROM i.batch_id
            AND m.ref_type='GOODS_ISSUE' AND m.ref_id=g.id AND m.ref_line_id=i.id
            AND m.movement_type='ISSUE' AND m.quantity=-i.quantity
            AND m.product_id=i.product_id AND m.location_id=i.location_id
            AND m.batch_id IS NOT DISTINCT FROM i.batch_id
            AND e.original_quantity=i.entered_quantity AND e.original_unit_id=i.entered_unit_id
            AND e.base_unit_id=i.base_unit_id AND e.factor=i.conversion_factor
            AND e.direction=i.conversion_direction
            AND e.conversion_id IS NOT DISTINCT FROM i.conversion_id
            AND e.conversion_version IS NOT DISTINCT FROM i.conversion_version
            AND p.original_result->'movements' @> jsonb_build_array(jsonb_build_object(
                'issueLineId',i.id,'salesOrderLineId',i.sales_order_item_id,
                'movementId',m.id,'signedBaseQuantity',m.quantity)), false)
            """;

    /** Shared issue validation for a reporting cohort whose scoped sales header is aliased as o. */
    public static String reportingIssues() {
        return ("""
                SELECT i.sales_order_item_id AS source,i.product_id,i.base_unit_id,i.quantity,p.posted_at,g.id AS document_id,
                       e.value_delta,e.currency,g.trusted_claims,
                       (p.issue_id IS NULL OR r.id IS NULL OR op.operation_id IS NULL OR e.movement_id IS NULL OR m.id IS NULL) AS missing,
                """ + VERIFIED_ISSUE + " AS verified " + ISSUES + """
                 AND g.status='COMPLETED' AND g.warehouse_id=:warehouse AND i.warehouse_id=:warehouse
                """).replace(":order","o.id").replace(":warehouse","o.warehouse_id");
    }
    private final SalesOrderService orders;
    private final GoodsIssuePostingStore posting;
    private final JdbcClient jdbc;

    SalesFulfillmentService(SalesOrderService orders, GoodsIssuePostingStore posting, JdbcClient jdbc) {
        this.orders = orders;
        this.posting = posting;
        this.jdbc = jdbc;
    }

    @PreAuthorize("hasAuthority('SALES_ORDER_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> get(long id, Trace reservationTrace, Trace issueTrace) {
        boolean inventory = has("INVENTORY_READ");
        boolean reserved = inventory && has("INVENTORY_RESERVE");
        boolean issues = has("GOODS_ISSUE_READ");
        boolean cost = issues && inventory && has("INVENTORY_COST_READ");
        if ((reservationTrace != null && !reserved) || (issueTrace != null && !issues)) {
            throw new AccessDeniedException("Fulfillment trace access denied");
        }
        var detail = orders.get(id);
        var order = detail.order();
        long warehouse = order.warehouseId();
        boolean frozenCommercial = has("SALES_PRICE_READ") && switch (order.status()) {
            case DRAFT -> false;
            case CANCELLED -> jdbc.sql("""
                    SELECT EXISTS (SELECT 1 FROM audit_logs WHERE entity_type='SALES_ORDER'
                        AND entity_id=:id AND action='SALES_ORDER_SUBMITTED')
                    """).param("id", Long.toString(id)).query(Boolean.class).single();
            default -> true;
        };
        Map<Long, Totals> totals = new LinkedHashMap<>();
        Map<Long, SalesOrderModels.Line> sources = new HashMap<>();
        detail.lines().forEach(line -> {
            totals.put(line.id(), new Totals());
            sources.put(line.id(), line);
        });
        String orderEvidence = jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM goods_issues g WHERE g.sales_order_id=:order
                    AND g.status='COMPLETED' AND NOT g.trusted_claims
                    AND NOT EXISTS (SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id)
                    UNION ALL
                    SELECT 1 FROM stock_movements m WHERE m.ref_type='SALES_ORDER' AND m.ref_id=:order
                )
                """).param("order", id).query(Boolean.class).single() ? "UNSUPPORTED_LEGACY" : "VERIFIED";
        for (var row : query("""
                SELECT r.sales_order_item_id, r.quantity,
                       b.warehouse_id=:warehouse AND b.product_id=s.product_id
                       AND r.product_id=s.product_id AND r.expires_at IS NULL AND c.operation_id IS NOT NULL
                       AND t.operation_id IS NULL AS valid,
                       EXISTS (SELECT 1 FROM goods_issue_items i JOIN goods_issues g ON g.id=i.goods_issue_id
                               WHERE i.reservation_id=r.id AND i.live_claim AND g.trusted_claims
                               AND g.sales_order_id=:order AND i.warehouse_id=:warehouse) AS claimed
                """ + RESERVATIONS + " AND r.status='ACTIVE'", id, warehouse).query().listOfRows()) {
            Totals line = totals.get(number(row, "sales_order_item_id"));
            if (Boolean.TRUE.equals(row.get("valid"))) {
                BigDecimal quantity = decimal(row, "quantity");
                line.active = line.active.add(quantity);
                if (Boolean.TRUE.equals(row.get("claimed"))) {
                    line.claimed = line.claimed.add(quantity);
                }
            } else {
                line.activeUnknown = true;
            }
        }
        boolean legacyOpen = false;
        String financeColumns = cost ? ", e.value_delta, e.currency" : "";
        for (var row : query("""
                SELECT i.sales_order_item_id, i.quantity, i.product_id, i.base_unit_id,
                       g.status, g.trusted_claims,
                """ + VERIFIED_ISSUE + " AS verified" + financeColumns + "\n" + ISSUES, id, warehouse).query().listOfRows()) {
            boolean trusted = Boolean.TRUE.equals(row.get("trusted_claims"));
            String status = (String) row.get("status");
            legacyOpen |= !trusted && Set.of("DRAFT", "PENDING_APPROVAL", "CONFIRMED").contains(status);
            if (!"COMPLETED".equals(status)) {
                continue;
            }
            long lineId = number(row, "sales_order_item_id");
            Totals line = totals.get(lineId);
            if (line == null) {
                orderEvidence = merge(orderEvidence, trusted ? "DISCREPANCY" : "UNSUPPORTED_LEGACY");
                continue;
            }
            var source = sources.get(lineId);
            if (!Boolean.TRUE.equals(row.get("verified")) || number(row, "product_id") != source.productId()
                    || number(row, "base_unit_id") != source.baseUnitId()) {
                line.issueEvidence = merge(line.issueEvidence, trusted ? "DISCREPANCY" : "UNSUPPORTED_LEGACY");
                continue;
            }
            line.issued = line.issued.add(decimal(row, "quantity"));
            if (cost) {
                BigDecimal delta = decimal(row, "value_delta");
                String currency = (String) row.get("currency");
                if (delta == null || delta.signum() > 0 || currency == null
                        || (line.currency != null && !line.currency.equals(currency))) {
                    line.costDiscrepancy = true;
                } else {
                    line.currency = currency;
                    line.cost = line.cost.subtract(delta);
                }
            }
        }
        for (long lineId : jdbc.sql("""
                SELECT DISTINCT r.sales_order_item_id
                FROM sales_order_items s JOIN stock_reservations r ON r.sales_order_item_id=s.id
                WHERE s.sales_order_id=:order AND r.status='FULFILLED'
                AND NOT EXISTS (
                    SELECT 1 FROM goods_issue_items i
                    JOIN goods_issue_posting_operations p ON p.issue_id=i.goods_issue_id
                    WHERE i.reservation_id=r.id AND i.sales_order_item_id=s.id
                )
                """).param("order", id).query(Long.class).list()) {
            Totals line = totals.get(lineId);
            if (verified(line.issueEvidence)) {
                line.issueEvidence = "DISCREPANCY";
            }
        }
        List<Map<String, Object>> lines = new ArrayList<>();
        String unattributed = orderEvidence;
        boolean anyIssued = false;
        boolean allFulfilled = !totals.isEmpty();
        var postingQuantities = posting.issued(id);
        for (var source : detail.lines()) {
            Totals line = totals.get(source.id());
            String evidence = merge(unattributed, line.issueEvidence);
            if (verified(evidence)
                    && line.issued.compareTo(postingQuantities.getOrDefault(source.id(), BigDecimal.ZERO)) != 0) {
                evidence = "DISCREPANCY";
            }
            BigDecimal issued = verified(evidence) ? line.issued : null;
            BigDecimal outstanding = issued == null ? null : source.baseQuantity().subtract(issued);
            BigDecimal active = line.activeUnknown ? null : line.active;
            BigDecimal capacity = outstanding == null || active == null ? null : outstanding.subtract(active);
            if (active == null || (outstanding != null && outstanding.signum() < 0)
                    || (capacity != null && capacity.signum() < 0)) {
                evidence = "DISCREPANCY";
            }
            String state = !verified(evidence) ? "INDETERMINATE"
                    : issued.signum() == 0 ? "UNISSUED"
                    : outstanding.signum() == 0 ? "FULFILLED" : "PARTIALLY_ISSUED";
            anyIssued |= issued != null && issued.signum() > 0;
            allFulfilled &= state.equals("FULFILLED");
            orderEvidence = merge(orderEvidence, evidence);
            var projection = fields("salesOrderLineId", source.id(), "productId", source.productId(),
                    "baseUnitId", source.baseUnitId(), "orderedBaseQuantity", source.baseQuantity(),
                    "activeReservedBaseQuantity", active, "issuedBaseQuantity", issued,
                    "outstandingBaseQuantity", outstanding, "remainingAllocationCapacity", capacity,
                    "fulfillmentState", state, "reconciliationStatus", evidence);
            if (reserved && issues) {
                projection.put("claimedReservedBaseQuantity", active == null || legacyOpen ? null : line.claimed);
                projection.put("unclaimedReservedBaseQuantity",
                        active == null || legacyOpen ? null : active.subtract(line.claimed));
            }
            if (frozenCommercial && source.unitPrice() != null) {
                projection.put("commercial", fields("enteredUnitId", source.orderUnitId(),
                        "enteredQuantity", source.quantity(), "unitPrice", source.unitPrice(),
                        "currency", order.currency(), "orderedAmount", source.quantity().multiply(source.unitPrice())));
            }
            if (cost) {
                String costStatus = line.costDiscrepancy ? "DISCREPANCY" : merge(unattributed, line.issueEvidence);
                projection.put("issueCost", fields("currency", line.currency,
                        "historicalIssuedValue", verified(costStatus) ? line.cost : null,
                        "financialEvidenceStatus", costStatus));
            }
            lines.add(projection);
        }
        var result = fields("salesOrderId", id, "warehouseId", warehouse, "orderStatus", order.status(),
                "fulfillmentState", !verified(orderEvidence) ? "INDETERMINATE"
                        : allFulfilled ? "FULFILLED" : anyIssued ? "PARTIALLY_ISSUED" : "UNISSUED",
                "reconciliationStatus", orderEvidence, "lines", lines);
        if (reservationTrace != null) {
            result.put("reservationTrace", page("""
                    SELECT DISTINCT r.id AS "reservationId", r.sales_order_item_id AS "salesOrderLineId",
                           r.quantity AS "baseQuantity", r.status AS "reservationStatus"
                    """ + RESERVATIONS + " AND b.warehouse_id=:warehouse AND r.id>:after ORDER BY r.id LIMIT :limit",
                    id, warehouse, reservationTrace, "reservationId"));
        }
        if (issueTrace != null) {
            String movement = reserved ? ", CASE WHEN " + VERIFIED_ISSUE + " THEN m.id END AS \"movementId\"" : "";
            result.put("issueTrace", page("""
                    SELECT g.id AS "goodsIssueId", i.id AS "goodsIssueLineId",
                           i.sales_order_item_id AS "salesOrderLineId", g.status AS "issueStatus",
                           CASE WHEN NOT g.trusted_claims THEN 'UNSUPPORTED_LEGACY'
                                WHEN g.status <> 'COMPLETED' OR
                    """ + VERIFIED_ISSUE + " THEN 'VERIFIED' ELSE 'DISCREPANCY' END AS \"evidenceStatus\""
                    + movement + "\n" + ISSUES + """
                     AND i.warehouse_id=:warehouse AND g.warehouse_id=:warehouse
                     AND (i.sales_order_id=:order OR i.sales_order_id IS NULL)
                     AND (g.sales_order_id=:order OR g.sales_order_id IS NULL)
                     AND i.id>:after ORDER BY i.id LIMIT :limit
                    """,
                    id, warehouse, issueTrace, "goodsIssueLineId"));
        }
        return result;
    }

    private Map<String, Object> page(String sql, long id, long warehouse, Trace trace, String key) {
        var rows = query(sql, id, warehouse).param("after", trace.after()).param("limit", trace.limit() + 1).query().listOfRows();
        var items = rows.subList(0, Math.min(rows.size(), trace.limit()));
        return fields("items", items, "nextAfterId", rows.size() > trace.limit()
                ? items.getLast().get(key) : null);
    }

    private JdbcClient.StatementSpec query(String sql, long id, long warehouse) {
        return jdbc.sql(sql).param("order", id).param("warehouse", warehouse);
    }

    private static boolean has(String permission) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(permission));
    }

    private static boolean verified(String evidence) {
        return evidence.equals("VERIFIED");
    }

    private static String merge(String first, String second) {
        if (first.equals("DISCREPANCY") || second.equals("DISCREPANCY")) {
            return "DISCREPANCY";
        }
        return verified(first) ? second : first;
    }

    private static long number(Map<String, Object> row, String key) {
        return row.get(key) instanceof Number number ? number.longValue() : 0;
    }

    private static BigDecimal decimal(Map<String, Object> row, String key) {
        return (BigDecimal) row.get(key);
    }

    private static Map<String, Object> fields(Object... pairs) {
        Map<String, Object> fields = new LinkedHashMap<>() {
            @Override
            public String toString() {
                return "Sales fulfillment projection";
            }
        };
        for (int index = 0; index < pairs.length; index += 2) {
            fields.put((String) pairs[index], pairs[index + 1]);
        }
        return fields;
    }

    private static class Totals {
        BigDecimal active = BigDecimal.ZERO;
        BigDecimal claimed = BigDecimal.ZERO;
        BigDecimal issued = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        String currency;
        String issueEvidence = "VERIFIED";
        boolean activeUnknown;
        boolean costDiscrepancy;
    }
}
