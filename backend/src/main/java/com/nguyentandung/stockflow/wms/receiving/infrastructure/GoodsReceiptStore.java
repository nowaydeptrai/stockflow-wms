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
        return jdbc.sql("""
                WITH linked AS (
                    SELECT id FROM goods_receipts WHERE purchase_order_id=:order
                    UNION
                    SELECT goods_receipt_id FROM goods_receipt_items WHERE purchase_order_id=:order
                ), movements AS (
                    SELECT m.* FROM stock_movements m JOIN linked l ON l.id=m.ref_id
                    WHERE m.ref_type='GOODS_RECEIPT'
                )
                SELECT i.purchase_order_item_id, i.quantity,
                       coalesce(r.status='COMPLETED' AND r.currency IS NOT NULL AND i.purchase_order_id=:order
                         AND i.entered_unit_id IS NOT NULL AND e.movement_id IS NOT NULL
                         AND m.warehouse_id=i.warehouse_id AND m.product_id=i.product_id AND m.location_id=i.location_id
                         AND m.batch_id IS NOT DISTINCT FROM i.batch_id AND m.quantity=i.quantity
                         AND e.currency=r.currency AND m.unit_cost=i.unit_cost
                         AND e.original_unit_id=i.entered_unit_id AND e.base_unit_id=i.base_unit_id
                         AND e.original_quantity=i.entered_quantity AND e.factor=i.conversion_factor
                         AND e.direction=i.conversion_direction
                         AND e.conversion_id IS NOT DISTINCT FROM i.conversion_id
                         AND e.conversion_version IS NOT DISTINCT FROM i.conversion_version
                         AND e.value_delta=i.quantity * i.unit_cost
                         AND (NOT :requireOperation OR EXISTS (
                            SELECT 1 FROM goods_receipt_posting_operations op
                            CROSS JOIN LATERAL jsonb_array_elements(op.original_result->'movements') link
                            WHERE op.receipt_id=r.id AND op.posted_version=r.version
                              AND link->>'receiptLineId'=i.id::text AND link->>'movementId'=m.id::text
                         )), false) AS verified
                FROM linked l JOIN goods_receipts r ON r.id=l.id
                LEFT JOIN goods_receipt_items i ON i.goods_receipt_id=r.id
                LEFT JOIN movements m ON m.ref_id=r.id AND m.ref_line_id=i.id AND m.movement_type='RECEIPT'
                LEFT JOIN stock_posting_evidence e ON e.movement_id=m.id
                WHERE r.status='COMPLETED' OR EXISTS (SELECT 1 FROM movements x WHERE x.ref_id=r.id)
                UNION ALL
                SELECT NULL, NULL, false FROM movements m
                WHERE m.movement_type<>'RECEIPT' OR NOT EXISTS (
                    SELECT 1 FROM goods_receipt_items i WHERE i.goods_receipt_id=m.ref_id AND i.id=m.ref_line_id)
                UNION ALL
                SELECT NULL, NULL, false FROM stock_movements
                WHERE ref_type='PURCHASE_ORDER' AND ref_id=:order AND movement_type='RECEIPT'
                """).param("order", order).param("requireOperation", requireOperation).query((rs, n) -> new Posted(
                rs.getObject("purchase_order_item_id", Long.class), rs.getBigDecimal("quantity"),
                rs.getBoolean("verified"))).list();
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
