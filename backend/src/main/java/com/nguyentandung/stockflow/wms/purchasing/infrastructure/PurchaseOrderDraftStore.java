package com.nguyentandung.stockflow.wms.purchasing.infrastructure;

import static com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels.*;

import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PurchaseOrderDraftStore {
    private static final String SCOPED = """
            FROM purchase_orders o
            WHERE o.warehouse_id IN (:scope) AND o.currency IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM purchase_order_items i
                              WHERE i.purchase_order_id=o.id AND i.order_unit_id IS NULL)
            """;

    private final JdbcClient jdbc;

    PurchaseOrderDraftStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> header(long id, Collection<Long> scope, boolean lock, boolean financial) {
        return jdbc.sql("SELECT o.* " + SCOPED + " AND o.id=:id" + (lock ? " FOR UPDATE OF o" : ""))
                .param("scope", scope).param("id", id)
                .query((rs, n) -> header(rs, financial)).optional();
    }

    public Page page(Collection<Long> scope, Filter filter, String order, boolean financial) {
        String where = SCOPED + """
                  AND (:warehouse::bigint IS NULL OR o.warehouse_id=:warehouse)
                  AND (:supplier::bigint IS NULL OR o.supplier_id=:supplier)
                  AND (:status::varchar IS NULL OR o.status=:status)
                  AND (:code::varchar IS NULL OR o.code=:code)
                  AND (:fromTime::timestamptz IS NULL OR o.created_at>=:fromTime)
                  AND (:toTime::timestamptz IS NULL OR o.created_at<:toTime)
                """;
        long total = filters("SELECT count(*) " + where, scope, filter).query(Long.class).single();
        List<Header> rows = filters("SELECT o.* " + where + " ORDER BY " + order + ", o.id ASC LIMIT :limit OFFSET :offset",
                scope, filter).param("limit", filter.size()).param("offset", (long) filter.page() * filter.size())
                .query((rs, n) -> header(rs, financial)).list();
        return new Page(rows, filter.page(), filter.size(), total);
    }

    private JdbcClient.StatementSpec filters(String query, Collection<Long> scope, Filter filter) {
        return jdbc.sql(query).param("scope", scope).param("warehouse", filter.warehouseId())
                .param("supplier", filter.supplierId()).param("status", filter.status() == null ? null : filter.status().name())
                .param("code", filter.code()).param("fromTime", utc(filter.createdFrom()))
                .param("toTime", utc(filter.createdBefore()));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    public List<Line> lines(long orderId, boolean financial) {
        return jdbc.sql("SELECT * FROM purchase_order_items WHERE purchase_order_id=:id ORDER BY id")
                .param("id", orderId).query((rs, n) -> new Line(rs.getLong("id"), rs.getLong("product_id"),
                        rs.getLong("order_unit_id"), rs.getLong("base_unit_id"), rs.getBigDecimal("quantity"),
                        rs.getBigDecimal("base_quantity"), rs.getObject("conversion_id", Long.class),
                        rs.getObject("conversion_version", Long.class), rs.getBigDecimal("conversion_factor"),
                        rs.getString("conversion_direction"), financial ? rs.getBigDecimal("unit_cost") : null)).list();
    }

    public void lockActor(long actor) {
        jdbc.sql("SELECT id FROM users WHERE id=:actor FOR SHARE").param("actor", actor).query(Long.class).single();
    }

    public void lockActorAndUnits(long actor) {
        lockActor(actor);
        jdbc.sql("SELECT 1 FROM pg_advisory_xact_lock_shared(941401, 2)").query(Integer.class).single();
    }

    public boolean activeUnit(long id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM units WHERE id=:id AND deleted_at IS NULL AND status='ACTIVE')")
                .param("id", id).query(Boolean.class).single();
    }

    public boolean activeConversion(long id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM unit_conversions WHERE id=:id AND status='ACTIVE')")
                .param("id", id).query(Boolean.class).single();
    }

    public Optional<Long> lockProduct(long id) {
        return jdbc.sql("SELECT base_unit_id FROM products WHERE id=:id AND deleted_at IS NULL AND status='ACTIVE' FOR UPDATE")
                .param("id", id).query(Long.class).optional();
    }

    public boolean lockSupplier(long id) {
        return jdbc.sql("SELECT id FROM suppliers WHERE id=:id AND deleted_at IS NULL AND status='ACTIVE' FOR SHARE")
                .param("id", id).query(Long.class).optional().isPresent();
    }

    public boolean lockWarehouse(long id) {
        return jdbc.sql("SELECT id FROM warehouses WHERE id=:id AND deleted_at IS NULL AND status='ACTIVE' FOR UPDATE")
                .param("id", id).query(Long.class).optional().isPresent();
    }

    public Optional<String> pinnedCurrency() {
        return jdbc.sql("SELECT currency FROM inventory_valuation_currency WHERE singleton").query(String.class).optional();
    }

    public long nextNumber(int year) {
        return jdbc.sql("SELECT next_document_number('PURCHASE_ORDER', :year)").param("year", year)
                .query(Long.class).single();
    }

    public Optional<Long> insert(String code, long warehouse, long supplier, String currency, LocalDate delivery,
                                 String note, long actor) {
        return jdbc.sql("""
                INSERT INTO purchase_orders (code,warehouse_id,supplier_id,currency,expected_delivery_on,note,created_by,updated_by)
                VALUES (:code,:warehouse,:supplier,:currency,:delivery,:note,:actor,:actor)
                ON CONFLICT (code) DO NOTHING RETURNING id
                """).param("code", code).param("warehouse", warehouse).param("supplier", supplier)
                .param("currency", currency).param("delivery", delivery).param("note", note).param("actor", actor)
                .query(Long.class).optional();
    }

    public void update(long id, long warehouse, long supplier, LocalDate delivery, String note, long actor) {
        jdbc.sql("""
                UPDATE purchase_orders SET warehouse_id=:warehouse,supplier_id=:supplier,expected_delivery_on=:delivery,
                    note=:note,updated_by=:actor,updated_at=now(),version=version+1 WHERE id=:id
                """).param("id", id).param("warehouse", warehouse).param("supplier", supplier)
                .param("delivery", delivery).param("note", note).param("actor", actor).update();
    }

    public void transition(long id, DocumentStatus status, long actor) {
        jdbc.sql("""
                UPDATE purchase_orders SET status=:status, updated_by=:actor,
                    updated_at=now(), version=version+1 WHERE id=:id
                """).param("id", id).param("status", status.name()).param("actor", actor).update();
    }

    public boolean hasCancellationBlocker(long order) {
        return jdbc.sql("""
                WITH linked_receipts AS (
                    SELECT id FROM goods_receipts WHERE purchase_order_id=:order
                    UNION
                    SELECT goods_receipt_id FROM goods_receipt_items WHERE purchase_order_id=:order
                )
                SELECT EXISTS (
                    SELECT 1 FROM goods_receipts gr JOIN linked_receipts l ON l.id=gr.id
                    WHERE gr.status IN ('DRAFT','PENDING_APPROVAL','CONFIRMED','COMPLETED')
                    UNION ALL
                    SELECT 1 FROM stock_movements m JOIN linked_receipts l ON l.id=m.ref_id
                    WHERE m.ref_type='GOODS_RECEIPT' AND m.movement_type='RECEIPT'
                    UNION ALL
                    SELECT 1 FROM stock_movements m
                    WHERE m.ref_type='PURCHASE_ORDER' AND m.ref_id=:order AND m.movement_type='RECEIPT'
                )
                """).param("order", order).query(Boolean.class).single();
    }

    public void saveLine(long order, Line line) {
        String sql = line.id() == 0 ? """
                INSERT INTO purchase_order_items (purchase_order_id,product_id,order_unit_id,base_unit_id,quantity,
                    base_quantity,conversion_id,conversion_version,conversion_factor,conversion_direction,unit_cost)
                VALUES (:order,:product,:unit,:base,:quantity,:baseQuantity,:conversion,:version,:factor,:direction,:price)
                """ : """
                UPDATE purchase_order_items SET product_id=:product,order_unit_id=:unit,base_unit_id=:base,
                    quantity=:quantity,base_quantity=:baseQuantity,conversion_id=:conversion,conversion_version=:version,
                    conversion_factor=:factor,conversion_direction=:direction,unit_cost=:price
                WHERE id=:id AND purchase_order_id=:order
                """;
        var statement = jdbc.sql(sql).param("order", order).param("product", line.productId())
                .param("unit", line.orderUnitId()).param("base", line.baseUnitId())
                .param("quantity", line.quantity()).param("baseQuantity", line.baseQuantity())
                .param("conversion", line.conversionId()).param("version", line.conversionVersion())
                .param("factor", line.conversionFactor()).param("direction", line.conversionDirection())
                .param("price", line.unitPrice());
        if (line.id() != 0) {
            statement.param("id", line.id());
        }
        statement.update();
    }

    public boolean hasReceiptReference(long order, Collection<Long> lines) {
        return !lines.isEmpty() && jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM goods_receipt_items
                               WHERE purchase_order_id=:order AND purchase_order_item_id IN (:lines))
                """).param("order", order).param("lines", lines).query(Boolean.class).single();
    }

    public void deleteLines(long order, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM purchase_order_items WHERE purchase_order_id=:order AND id IN (:ids)")
                    .param("order", order).param("ids", ids).update();
        }
    }

    private static Header header(ResultSet rs, boolean financial) throws SQLException {
        return new Header(rs.getLong("id"), rs.getString("code"), DocumentStatus.valueOf(rs.getString("status")),
                rs.getLong("warehouse_id"), rs.getLong("supplier_id"), rs.getObject("expected_delivery_on", LocalDate.class),
                rs.getString("note"), rs.getLong("version"), rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant(), financial ? rs.getString("currency") : null);
    }
}
