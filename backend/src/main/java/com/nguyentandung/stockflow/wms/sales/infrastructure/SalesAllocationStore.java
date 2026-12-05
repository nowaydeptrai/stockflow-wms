package com.nguyentandung.stockflow.wms.sales.infrastructure;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SalesAllocationStore {
    public record Coordinate(long balanceId, long warehouseId, long locationId, long productId, Long batchId) {}
    public record Allocation(long id, long salesOrderLineId, long balanceId, long warehouseId, long locationId,
                             long productId, Long batchId, BigDecimal baseQuantity, String status) {
        public Coordinate coordinate() {
            return new Coordinate(balanceId, warehouseId, locationId, productId, batchId);
        }
    }
    public record Evidence(long reservationId, String action) {}
    public record Page(List<Allocation> content, int page, int size, long totalElements) {}

    private static final String OWNER = """
            FROM stock_reservations r JOIN sales_order_items i ON i.id=r.sales_order_item_id
            JOIN stock_balances b ON b.id=r.stock_balance_id
            WHERE i.sales_order_id=:order AND b.warehouse_id=:warehouse AND b.product_id=i.product_id
              AND r.product_id=i.product_id AND r.expires_at IS NULL
              AND EXISTS (SELECT 1 FROM stock_reservation_operations c WHERE c.reservation_id=r.id AND c.action='CREATE')
            """;
    private static final String PROJECTION = """
            SELECT r.id,i.id AS sales_order_line_id,b.id AS balance_id,b.warehouse_id,b.location_id,
                   b.product_id,b.batch_id,r.quantity AS base_quantity,r.status
            """;

    private final JdbcClient jdbc;

    SalesAllocationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Page page(long order, long warehouse, Long line, int page, int size) {
        String where = OWNER + " AND (:line::bigint IS NULL OR i.id=:line)";
        long count = scoped("SELECT count(*) " + where, order, warehouse)
                .param("line", line).query(Long.class).single();
        var rows = scoped(PROJECTION + where + " ORDER BY r.id LIMIT :size OFFSET :offset", order, warehouse)
                .param("line", line).param("size", size).param("offset", (long) page * size).query(Allocation.class).list();
        return new Page(rows, page, size, count);
    }

    public Optional<Allocation> allocation(long order, long warehouse, long id) {
        return scoped(PROJECTION + OWNER + " AND r.id=:id", order, warehouse)
                .param("id", id).query(Allocation.class).optional();
    }

    public Optional<Coordinate> coordinate(long warehouse, long balance) {
        return jdbc.sql("""
                SELECT id AS balance_id,warehouse_id,location_id,product_id,batch_id FROM stock_balances
                WHERE warehouse_id=:warehouse AND id=:id
                """).param("warehouse", warehouse).param("id", balance).query(Coordinate.class).optional();
    }

    public Optional<Evidence> evidence(UUID key) {
        return jdbc.sql("SELECT reservation_id,action FROM stock_reservation_operations WHERE operation_id=:id")
                .param("id", key).query(Evidence.class).optional();
    }

    public boolean hasCompetingIssueClaim(long reservation, Long ownLine) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM goods_issue_items WHERE reservation_id=:reservation AND live_claim
                    AND (:ownLine::bigint IS NULL OR id<>:ownLine))
                """).param("reservation", reservation).param("ownLine", ownLine).query(Boolean.class).single();
    }

    public boolean hasUnresolvedOpenIssue(long order) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM goods_issues g WHERE g.status IN ('DRAFT','PENDING_APPROVAL','CONFIRMED')
                    AND (g.sales_order_id=:order OR EXISTS (
                        SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id AND i.sales_order_id=:order))
                    AND (NOT g.trusted_claims OR EXISTS (SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id
                        AND (i.reservation_id IS NULL OR NOT i.live_claim))))
                """).param("order", order).query(Boolean.class).single();
    }

    public boolean hasUnverifiedDemand(long order, long warehouse, long line) {
        return scoped("""
                WITH verified AS (
                    SELECT r.id AS reservation_id,m.id AS movement_id,g.id AS issue_id
                    FROM stock_reservations r JOIN stock_balances b ON b.id=r.stock_balance_id
                    JOIN stock_reservation_operations op ON op.reservation_id=r.id AND op.action='CONSUME'
                    JOIN stock_posting_evidence e ON e.movement_id=op.movement_id
                    JOIN stock_movements m ON m.id=e.movement_id AND m.ref_type='GOODS_ISSUE' AND m.movement_type='ISSUE'
                    JOIN goods_issues g ON g.id=m.ref_id AND g.status='COMPLETED'
                    JOIN goods_issue_items i ON i.id=m.ref_line_id AND i.goods_issue_id=g.id
                    WHERE r.sales_order_item_id=:line AND r.status='FULFILLED'
                      AND g.sales_order_id=:order AND i.sales_order_id=:order AND i.sales_order_item_id=:line
                      AND g.warehouse_id=:warehouse AND i.warehouse_id=:warehouse
                      AND b.warehouse_id=:warehouse AND m.warehouse_id=:warehouse
                      AND m.location_id=b.location_id AND i.location_id=b.location_id
                      AND m.product_id=r.product_id AND i.product_id=r.product_id
                      AND m.batch_id IS NOT DISTINCT FROM b.batch_id AND i.batch_id IS NOT DISTINCT FROM b.batch_id
                      AND m.quantity=-r.quantity AND i.quantity=r.quantity
                )
                SELECT EXISTS (
                    SELECT 1 FROM stock_reservations r JOIN stock_balances b ON b.id=r.stock_balance_id
                    WHERE r.sales_order_item_id=:line AND r.status IN ('ACTIVE','FULFILLED')
                      AND (b.warehouse_id<>:warehouse OR r.expires_at IS NOT NULL OR NOT EXISTS (
                          SELECT 1 FROM stock_reservation_operations c WHERE c.reservation_id=r.id AND c.action='CREATE')
                          OR (r.status='FULFILLED') <> EXISTS (SELECT 1 FROM verified v WHERE v.reservation_id=r.id)
                          OR EXISTS (SELECT 1 FROM stock_reservation_operations x WHERE x.reservation_id=r.id
                                     AND (x.action='RELEASE' OR (x.action='CONSUME' AND r.status='ACTIVE'))))
                    UNION ALL
                    SELECT 1 FROM goods_issue_items i JOIN goods_issues g ON g.id=i.goods_issue_id
                    WHERE i.sales_order_item_id=:line AND g.status='COMPLETED'
                      AND NOT EXISTS (SELECT 1 FROM verified v JOIN stock_movements m ON m.id=v.movement_id
                                      WHERE v.issue_id=g.id AND m.ref_line_id=i.id)
                    UNION ALL
                    SELECT 1 FROM goods_issues g WHERE g.sales_order_id=:order AND g.status='COMPLETED'
                      AND NOT EXISTS (SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id)
                    UNION ALL
                    SELECT 1 FROM stock_movements m WHERE NOT EXISTS (SELECT 1 FROM verified v WHERE v.movement_id=m.id)
                      AND ((m.ref_type='SALES_ORDER' AND m.ref_id=:order)
                        OR (m.ref_type='GOODS_ISSUE' AND EXISTS (
                            SELECT 1 FROM goods_issues g WHERE g.id=m.ref_id AND
                            (g.sales_order_id=:order OR EXISTS (SELECT 1 FROM goods_issue_items i
                                WHERE i.goods_issue_id=g.id AND i.sales_order_id=:order)))
                            AND NOT EXISTS (SELECT 1 FROM goods_issue_items i WHERE i.id=m.ref_line_id
                                AND i.goods_issue_id=m.ref_id AND i.sales_order_item_id<>:line)))
                )
                """, order, warehouse).param("line", line).query(Boolean.class).single();
    }

    public long lockProduct(long id) {
        return jdbc.sql("SELECT base_unit_id FROM products WHERE id=:id FOR UPDATE")
                .param("id", id).query(Long.class).single();
    }

    public void lockLocation(long id) {
        jdbc.sql("SELECT id FROM locations WHERE id=:id FOR UPDATE").param("id", id).query(Long.class).single();
    }

    private JdbcClient.StatementSpec scoped(String sql, long order, long warehouse) {
        return jdbc.sql(sql).param("order", order).param("warehouse", warehouse);
    }
}
