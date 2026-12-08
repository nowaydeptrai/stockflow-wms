package com.nguyentandung.stockflow.wms.receiving.infrastructure;

import static com.nguyentandung.stockflow.wms.receiving.application.GoodsReceiptModels.*;

import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class GoodsReceiptStore {
    private static final String SCOPED = """
            FROM goods_receipts r
            WHERE r.warehouse_id IN (:scope) AND r.currency IS NOT NULL
                AND NOT EXISTS (SELECT 1 FROM goods_receipt_items i
                                WHERE i.goods_receipt_id=r.id AND i.entered_unit_id IS NULL)
            """;

    private final JdbcClient jdbc;

    GoodsReceiptStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> header(long id, Collection<Long> scope, boolean lock, boolean financial) {
        return jdbc.sql("SELECT r.* " + SCOPED + " AND r.id=:id" + (lock ? " FOR UPDATE OF r" : ""))
                .param("scope", scope).param("id", id).query((rs, n) -> header(rs, financial)).optional();
    }

    public Page page(Collection<Long> scope, Filter filter, String sort, boolean financial) {
        String where = SCOPED + """
                  AND (:warehouse::bigint IS NULL OR r.warehouse_id=:warehouse)
                  AND (:supplier::bigint IS NULL OR r.supplier_id=:supplier)
                  AND (:purchaseOrder::bigint IS NULL OR r.purchase_order_id=:purchaseOrder)
                  AND (:status::varchar IS NULL OR r.status=:status)
                  AND (:code::varchar IS NULL OR r.code=:code)
                  AND (:fromTime::timestamptz IS NULL OR r.created_at>=:fromTime)
                  AND (:toTime::timestamptz IS NULL OR r.created_at<:toTime)
                """;
        long total = filters("SELECT count(*) " + where, scope, filter).query(Long.class).single();
        var rows = filters("SELECT r.* " + where + " ORDER BY " + sort + ", r.id ASC LIMIT :limit OFFSET :offset",
                scope, filter).param("limit", filter.size()).param("offset", (long) filter.page() * filter.size())
                .query((rs, n) -> header(rs, financial)).list();
        return new Page(rows, filter.page(), filter.size(), total);
    }

    private JdbcClient.StatementSpec filters(String sql, Collection<Long> scope, Filter filter) {
        return jdbc.sql(sql).param("scope", scope).param("warehouse", filter.warehouseId())
                .param("supplier", filter.supplierId()).param("purchaseOrder", filter.purchaseOrderId())
                .param("status", filter.status() == null ? null : filter.status().name()).param("code", filter.code())
                .param("fromTime", utc(filter.createdFrom())).param("toTime", utc(filter.createdBefore()));
    }

    public List<Line> lines(long id, boolean financial) {
        return jdbc.sql("""
                SELECT i.*, b.expires_on IS NOT NULL AS expiry
                FROM goods_receipt_items i LEFT JOIN batches b ON b.id=i.batch_id
                WHERE i.goods_receipt_id=:id ORDER BY i.id
                """).param("id", id).query((rs, n) -> new Line(rs.getLong("id"), rs.getLong("purchase_order_item_id"),
                rs.getLong("product_id"), rs.getLong("location_id"), rs.getObject("batch_id", Long.class),
                new Snapshot(rs.getLong("entered_unit_id"), rs.getLong("base_unit_id"),
                        rs.getBigDecimal("entered_quantity"), rs.getBigDecimal("quantity"),
                        rs.getObject("conversion_id", Long.class), rs.getObject("conversion_version", Long.class),
                        rs.getBigDecimal("conversion_factor"), rs.getString("conversion_direction")),
                financial ? rs.getBigDecimal("unit_cost") : null, rs.getBoolean("expiry"))).list();
    }

    public record Product(long baseUnit, boolean trackBatch) {}

    public Optional<Product> lockProduct(long id) {
        return jdbc.sql("""
                SELECT base_unit_id,track_batch FROM products
                WHERE id=:id AND deleted_at IS NULL AND status='ACTIVE' FOR UPDATE
                """).param("id", id).query((rs, n) -> new Product(rs.getLong("base_unit_id"), rs.getBoolean("track_batch")))
                .optional();
    }

    public record Batch(long product, boolean dated) {}

    public Optional<Batch> lockBatch(long id) {
        return jdbc.sql("SELECT product_id,expires_on IS NOT NULL AS dated FROM batches WHERE id=:id FOR SHARE")
                .param("id", id).query((rs, n) -> new Batch(rs.getLong("product_id"), rs.getBoolean("dated"))).optional();
    }

    public boolean lockLocation(long warehouse, long location) {
        return jdbc.sql("""
                SELECT id FROM locations WHERE warehouse_id=:warehouse AND id=:location
                    AND deleted_at IS NULL AND status='ACTIVE' FOR UPDATE
                """).param("warehouse", warehouse).param("location", location).query(Long.class).optional().isPresent();
    }

    public long nextNumber(int year) {
        return jdbc.sql("SELECT next_document_number('GOODS_RECEIPT', :year)").param("year", year)
                .query(Long.class).single();
    }

    public Optional<Long> insert(String code, long order, long warehouse, long supplier, String currency,
                                 Instant receivedAt, String note, long actor) {
        return jdbc.sql("""
                INSERT INTO goods_receipts (code,purchase_order_id,warehouse_id,supplier_id,currency,received_at,note,created_by,updated_by)
                VALUES (:code,:order,:warehouse,:supplier,:currency,:receivedAt,:note,:actor,:actor)
                ON CONFLICT (code) DO NOTHING RETURNING id
                """).param("code", code).param("order", order).param("warehouse", warehouse).param("supplier", supplier)
                .param("currency", currency).param("receivedAt", utc(receivedAt)).param("note", note).param("actor", actor)
                .query(Long.class).optional();
    }

    public void edit(long id, Instant receivedAt, String note, long actor) {
        jdbc.sql("""
                UPDATE goods_receipts SET received_at=:receivedAt,note=:note,updated_by=:actor,
                    updated_at=now(),version=version+1 WHERE id=:id
                """).param("id", id).param("receivedAt", utc(receivedAt)).param("note", note).param("actor", actor).update();
    }

    public void transition(long id, DocumentStatus state, long actor) {
        jdbc.sql("""
                UPDATE goods_receipts SET status=:state,updated_by=:actor,updated_at=now(),version=version+1 WHERE id=:id
                """).param("id", id).param("state", state.name()).param("actor", actor).update();
    }

    public void saveLine(Header receipt, Line line) {
        String sql = line.id() == 0 ? """
                INSERT INTO goods_receipt_items (goods_receipt_id,warehouse_id,purchase_order_id,purchase_order_item_id,
                    product_id,location_id,batch_id,entered_quantity,entered_unit_id,base_unit_id,quantity,unit_cost,
                    conversion_id,conversion_version,conversion_factor,conversion_direction)
                VALUES (:receipt,:warehouse,:order,:source,:product,:location,:batch,:entered,:unit,:base,:quantity,:cost,
                    :conversion,:version,:factor,:direction)
                """ : """
                UPDATE goods_receipt_items SET purchase_order_item_id=:source,product_id=:product,location_id=:location,
                    batch_id=:batch,entered_quantity=:entered,entered_unit_id=:unit,base_unit_id=:base,quantity=:quantity,
                    unit_cost=:cost,conversion_id=:conversion,conversion_version=:version,conversion_factor=:factor,
                    conversion_direction=:direction WHERE id=:id AND goods_receipt_id=:receipt
                """;
        Snapshot snapshot = line.conversion();
        var statement = jdbc.sql(sql).param("receipt", receipt.id()).param("source", line.purchaseOrderLineId())
                .param("product", line.productId()).param("location", line.locationId()).param("batch", line.batchId())
                .param("entered", snapshot.enteredQuantity()).param("unit", snapshot.enteredUnitId())
                .param("base", snapshot.baseUnitId()).param("quantity", snapshot.baseQuantity())
                .param("cost", line.baseUnitCost()).param("conversion", snapshot.conversionId())
                .param("version", snapshot.conversionVersion()).param("factor", snapshot.factor())
                .param("direction", snapshot.direction());
        if (line.id() == 0) {
            statement.param("warehouse", receipt.warehouseId()).param("order", receipt.purchaseOrderId());
        } else {
            statement.param("id", line.id());
        }
        statement.update();
    }

    public void deleteLines(long id, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM goods_receipt_items WHERE goods_receipt_id=:id AND id IN (:ids)")
                    .param("id", id).param("ids", ids).update();
        }
    }

    public boolean hasMovement(long id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM stock_movements WHERE ref_type='GOODS_RECEIPT' AND ref_id=:id)")
                .param("id", id).query(Boolean.class).single();
    }

    public record Posted(Long source, BigDecimal quantity, boolean verified) {}

    public List<Posted> posted(long order) {
        return posted(order, false);
    }

    public List<Posted> posted(long order, boolean requireOperation) {
        return jdbc.sql(HISTORY + """
                SELECT source, quantity, quantity_status='VERIFIED' AND financial_status='VERIFIED' AS verified
                FROM history
                """).param("order", order).param("requireOperation", requireOperation)
                .query((rs, n) -> new Posted(rs.getObject("source", Long.class), rs.getBigDecimal("quantity"),
                        rs.getBoolean("verified"))).list();
    }

    // Quantity and financial checks share a source but remain independent for read authorization.
    private static final String HISTORY = """
            WITH linked AS (
                SELECT id FROM goods_receipts WHERE purchase_order_id=:order
                UNION
                SELECT goods_receipt_id FROM goods_receipt_items WHERE purchase_order_id=:order
            ), movements AS (
                SELECT m.* FROM stock_movements m JOIN linked l ON l.id=m.ref_id
                WHERE m.ref_type='GOODS_RECEIPT'
            ), history AS (
                SELECT i.purchase_order_item_id AS source, i.quantity, r.id AS receipt_id,
                       i.id AS receipt_line_id, r.warehouse_id, m.id AS movement_id, e.value_delta,
                       CASE
                         WHEN r.status <> 'COMPLETED' THEN 'UNPOSTED_EVIDENCE'
                         WHEN r.currency IS NULL OR (i.id IS NOT NULL AND i.entered_unit_id IS NULL)
                           THEN 'UNRESOLVED_LEGACY'
                         WHEN i.id IS NULL OR m.id IS NULL OR e.movement_id IS NULL THEN 'MISSING_LINE_EVIDENCE'
                         WHEN r.purchase_order_id IS DISTINCT FROM po.id OR i.purchase_order_id IS DISTINCT FROM po.id
                           OR r.supplier_id <> po.supplier_id OR r.warehouse_id IS DISTINCT FROM po.warehouse_id
                           OR m.warehouse_id <> i.warehouse_id OR m.product_id <> i.product_id OR m.location_id <> i.location_id
                           OR m.batch_id IS DISTINCT FROM i.batch_id OR m.quantity <> i.quantity
                           OR (:requireOperation AND m.posting_key <> 'GOODS_RECEIPT:' || r.id || ':' || i.id || ':RECEIPT')
                           OR e.original_unit_id <> i.entered_unit_id OR e.base_unit_id <> i.base_unit_id
                           OR e.original_quantity <> i.entered_quantity OR e.factor <> i.conversion_factor
                           OR e.direction <> i.conversion_direction
                           OR e.conversion_id IS DISTINCT FROM i.conversion_id
                           OR e.conversion_version IS DISTINCT FROM i.conversion_version THEN 'LINE_MISMATCH'
                         WHEN :requireOperation AND op.receipt_id IS NULL THEN 'MISSING_OPERATION_EVIDENCE'
                         WHEN :requireOperation AND (op.posted_version <> r.version
                           OR jsonb_array_length(op.original_result->'movements') <> (
                               SELECT count(*) FROM goods_receipt_items x WHERE x.goods_receipt_id=r.id
                           )
                           OR 1 <> (SELECT count(*) FROM jsonb_array_elements(op.original_result->'movements') link
                               WHERE link->>'receiptLineId'=i.id::text AND link->>'movementId'=m.id::text))
                           THEN 'OPERATION_MISMATCH'
                         ELSE 'VERIFIED'
                       END AS quantity_status,
                       CASE WHEN e.movement_id IS NULL THEN 'MISSING_VALUE_EVIDENCE'
                            WHEN e.currency IS DISTINCT FROM r.currency OR r.currency IS DISTINCT FROM po.currency
                              OR m.unit_cost <> i.unit_cost OR e.value_delta <> i.quantity * i.unit_cost
                              OR i.unit_cost <= 0 OR i.unit_cost IS DISTINCT FROM CASE p.conversion_direction
                                   WHEN 'DIRECT' THEN div(p.unit_cost * 2000000 + p.conversion_factor,
                                       nullif(p.conversion_factor * 2,0)) * 0.000001
                                   WHEN 'RECIPROCAL' THEN round(p.unit_cost * p.conversion_factor,6)
                                   WHEN 'IDENTITY' THEN p.unit_cost END
                              THEN 'VALUE_MISMATCH'
                            ELSE 'VERIFIED' END AS financial_status
                FROM linked l JOIN goods_receipts r ON r.id=l.id
                JOIN purchase_orders po ON po.id=:order
                LEFT JOIN goods_receipt_items i ON i.goods_receipt_id=r.id
                LEFT JOIN purchase_order_items p ON p.id=i.purchase_order_item_id
                LEFT JOIN movements m ON m.ref_id=r.id AND m.ref_line_id=i.id AND m.movement_type='RECEIPT'
                LEFT JOIN stock_posting_evidence e ON e.movement_id=m.id
                LEFT JOIN goods_receipt_posting_operations op ON op.receipt_id=r.id
                WHERE r.status='COMPLETED' OR op.receipt_id IS NOT NULL
                      OR EXISTS (SELECT 1 FROM movements x WHERE x.ref_id=r.id)
                UNION ALL
                SELECT NULL, NULL, r.id, NULL, r.warehouse_id, m.id, NULL, 'ORPHAN_MOVEMENT', 'MISSING_VALUE_EVIDENCE'
                FROM movements m JOIN goods_receipts r ON r.id=m.ref_id
                WHERE m.movement_type<>'RECEIPT' OR NOT EXISTS (
                    SELECT 1 FROM goods_receipt_items i WHERE i.goods_receipt_id=m.ref_id AND i.id=m.ref_line_id)
                UNION ALL
                SELECT NULL, NULL, NULL, NULL, warehouse_id, id, NULL, 'UNRESOLVED_LEGACY', 'MISSING_VALUE_EVIDENCE'
                FROM stock_movements WHERE ref_type='PURCHASE_ORDER' AND ref_id=:order AND movement_type='RECEIPT'
            )
            """;

    /** Correlated evidence for reporting cohorts whose scoped purchase header is aliased as o. */
    public static String reportingHistory() {
        return HISTORY.replace(":order", "o.id").replace(":requireOperation", "true")
                .replace("SELECT id FROM goods_receipts WHERE purchase_order_id=o.id",
                        "SELECT id FROM goods_receipts WHERE purchase_order_id=o.id AND warehouse_id=o.warehouse_id")
                .replace("SELECT goods_receipt_id FROM goods_receipt_items WHERE purchase_order_id=o.id",
                        "SELECT goods_receipt_id FROM goods_receipt_items WHERE purchase_order_id=o.id AND warehouse_id=o.warehouse_id")
                .replace("OR r.supplier_id <> po.supplier_id", "OR p.product_id IS DISTINCT FROM i.product_id OR p.base_unit_id IS DISTINCT FROM i.base_unit_id OR r.supplier_id <> po.supplier_id")
                .replace("WHERE m.ref_type='GOODS_RECEIPT'", "WHERE m.ref_type='GOODS_RECEIPT' AND m.warehouse_id=o.warehouse_id")
                .replace("JOIN goods_receipts r ON r.id=l.id", "JOIN goods_receipts r ON r.id=l.id AND r.warehouse_id=o.warehouse_id")
                .replace("LEFT JOIN goods_receipt_items i ON i.goods_receipt_id=r.id",
                        "LEFT JOIN goods_receipt_items i ON i.goods_receipt_id=r.id AND i.warehouse_id=o.warehouse_id")
                .replace("ref_id=o.id AND movement_type='RECEIPT'", "ref_id=o.id AND movement_type='RECEIPT' AND warehouse_id=o.warehouse_id");
    }
    public record Reconciled(Long source, BigDecimal received, long quantityProblems, long legacy,
                             BigDecimal verifiedValue, long financialProblems) {}

    public List<Reconciled> reconcile(long order, boolean financial) {
        return jdbc.sql(HISTORY + """
                SELECT source, coalesce(sum(quantity) FILTER (WHERE quantity_status='VERIFIED'),0) AS received,
                       count(*) FILTER (WHERE quantity_status<>'VERIFIED') AS quantity_problems,
                       count(*) FILTER (WHERE quantity_status='UNRESOLVED_LEGACY') AS legacy,
                       CASE WHEN :financial THEN coalesce(sum(value_delta) FILTER (
                           WHERE quantity_status='VERIFIED' AND financial_status='VERIFIED'),0) END AS verified_value,
                       CASE WHEN :financial THEN count(*) FILTER (
                           WHERE quantity_status<>'VERIFIED' OR financial_status<>'VERIFIED') END AS financial_problems
                FROM history GROUP BY source
                """).param("order", order).param("requireOperation", true).param("financial", financial)
                .query((rs, n) -> new Reconciled(rs.getObject("source", Long.class), rs.getBigDecimal("received"),
                        rs.getLong("quantity_problems"), rs.getLong("legacy"), rs.getBigDecimal("verified_value"),
                        rs.getLong("financial_problems"))).list();
    }

    public record TraceRow(Long source, long receipt, Long receiptLine, Long movement, BigDecimal quantity,
                           String quantityStatus, String financialStatus, BigDecimal appliedValue) {}
    public record TracePage(List<TraceRow> rows, int page, int size, long totalElements) {}

    public TracePage trace(long order, long warehouse, Long receipt, int page, int size,
                           boolean inventory, boolean financial) {
        String where = " FROM history WHERE warehouse_id=:warehouse AND receipt_id IS NOT NULL"
                + " AND (:receipt::bigint IS NULL OR receipt_id=:receipt)";
        long count = traceQuery("SELECT count(*)" + where, order, warehouse, receipt).query(Long.class).single();
        var rows = traceQuery("""
                SELECT source, receipt_id, receipt_line_id, quantity, quantity_status,
                       CASE WHEN :inventory THEN movement_id END AS visible_movement,
                       CASE WHEN :financial THEN financial_status END AS visible_value_status,
                       CASE WHEN :financial AND quantity_status='VERIFIED' AND financial_status='VERIFIED'
                            THEN value_delta END AS visible_value
                """ + where + """
                 ORDER BY source NULLS LAST, receipt_id, receipt_line_id NULLS LAST, movement_id NULLS LAST
                 LIMIT :size OFFSET :offset
                """, order, warehouse, receipt).param("inventory", inventory).param("financial", financial)
                .param("size", size).param("offset", (long) page * size).query((rs, n) -> new TraceRow(
                        rs.getObject("source", Long.class), rs.getLong("receipt_id"), rs.getObject("receipt_line_id", Long.class),
                        rs.getObject("visible_movement", Long.class), rs.getBigDecimal("quantity"),
                        rs.getString("quantity_status"), rs.getString("visible_value_status"), rs.getBigDecimal("visible_value")))
                .list();
        return new TracePage(rows, page, size, count);
    }

    private JdbcClient.StatementSpec traceQuery(String select, long order, long warehouse, Long receipt) {
        return jdbc.sql(HISTORY + select).param("order", order).param("requireOperation", true)
                .param("warehouse", warehouse).param("receipt", receipt);
    }

    private static OffsetDateTime utc(Instant date) {
        return date == null ? null : date.atOffset(ZoneOffset.UTC);
    }

    private static Instant time(ResultSet rs, String column) throws SQLException {
        OffsetDateTime result = rs.getObject(column, OffsetDateTime.class);
        return result == null ? null : result.toInstant();
    }

    private static Header header(ResultSet rs, boolean financial) throws SQLException {
        return new Header(rs.getLong("id"), rs.getString("code"), DocumentStatus.valueOf(rs.getString("status")),
                rs.getLong("warehouse_id"), rs.getLong("supplier_id"), rs.getLong("purchase_order_id"),
                time(rs, "received_at"), rs.getString("note"), rs.getLong("version"), time(rs, "created_at"),
                time(rs, "updated_at"), financial ? rs.getString("currency") : null);
    }
}
