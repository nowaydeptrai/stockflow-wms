package com.nguyentandung.stockflow.wms.sales.infrastructure;

import static com.nguyentandung.stockflow.wms.sales.application.SalesOrderModels.*;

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
public class SalesOrderDraftStore {
    private static final String SCOPED = """
            FROM sales_orders o
            WHERE o.warehouse_id IN (:scope) AND o.currency IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM sales_order_items i
                              WHERE i.sales_order_id=o.id AND i.order_unit_id IS NULL)
            """;

    private final JdbcClient jdbc;

    SalesOrderDraftStore(JdbcClient jdbc) {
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
                  AND (:customer::bigint IS NULL OR o.customer_id=:customer)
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
                .param("customer", filter.customerId()).param("status", filter.status() == null ? null : filter.status().name())
                .param("code", filter.code()).param("fromTime", utc(filter.createdFrom()))
                .param("toTime", utc(filter.createdBefore()));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    public List<Line> lines(long orderId, boolean financial) {
        return jdbc.sql("SELECT * FROM sales_order_items WHERE sales_order_id=:id ORDER BY id")
                .param("id", orderId).query((rs, n) -> new Line(rs.getLong("id"), rs.getLong("product_id"),
                        rs.getLong("order_unit_id"), rs.getLong("base_unit_id"), rs.getBigDecimal("entered_quantity"),
                        rs.getBigDecimal("quantity"), rs.getObject("conversion_id", Long.class),
                        rs.getObject("conversion_version", Long.class), rs.getBigDecimal("conversion_factor"),
                        rs.getString("conversion_direction"), financial ? rs.getBigDecimal("unit_price") : null)).list();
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

    public boolean lockCustomer(long id) {
        return jdbc.sql("SELECT id FROM customers WHERE id=:id AND deleted_at IS NULL AND status='ACTIVE' FOR SHARE")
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
        return jdbc.sql("SELECT next_document_number('SALES_ORDER', :year)").param("year", year)
                .query(Long.class).single();
    }

    public Optional<Long> insert(String code, long warehouse, long customer, String currency, LocalDate delivery,
                                 String note, long actor) {
        return jdbc.sql("""
                INSERT INTO sales_orders (code,warehouse_id,customer_id,currency,requested_delivery_on,note,created_by,updated_by)
                VALUES (:code,:warehouse,:customer,:currency,:delivery,:note,:actor,:actor)
                ON CONFLICT (code) DO NOTHING RETURNING id
                """).param("code", code).param("warehouse", warehouse).param("customer", customer)
                .param("currency", currency).param("delivery", delivery).param("note", note).param("actor", actor)
                .query(Long.class).optional();
    }

    public void update(long id, long warehouse, long customer, LocalDate delivery, String note, long actor) {
        jdbc.sql("""
                UPDATE sales_orders SET warehouse_id=:warehouse,customer_id=:customer,requested_delivery_on=:delivery,
                    note=:note,updated_by=:actor,updated_at=now(),version=version+1 WHERE id=:id
                """).param("id", id).param("warehouse", warehouse).param("customer", customer)
                .param("delivery", delivery).param("note", note).param("actor", actor).update();
    }

    public void transition(long id, DocumentStatus status, long actor) {
        jdbc.sql("""
                UPDATE sales_orders SET status=:status, updated_by=:actor,
                    updated_at=now(), version=version+1 WHERE id=:id
                """).param("id", id).param("status", status.name()).param("actor", actor).update();
    }

    public boolean hasCancellationBlocker(long order) {
        return jdbc.sql("""
                WITH linked_issues AS (
                    SELECT id FROM goods_issues WHERE sales_order_id=:order
                    UNION
                    SELECT goods_issue_id FROM goods_issue_items WHERE sales_order_id=:order
                )
                SELECT EXISTS (
                    SELECT 1 FROM linked_issues g JOIN goods_issues i ON i.id=g.id
                    WHERE i.status IN ('DRAFT','PENDING_APPROVAL','CONFIRMED','COMPLETED')
                    UNION ALL
                    SELECT 1 FROM stock_movements m JOIN linked_issues g ON g.id=m.ref_id
                    WHERE m.ref_type='GOODS_ISSUE'
                    UNION ALL
                    SELECT 1 FROM stock_movements WHERE ref_type='SALES_ORDER' AND ref_id=:order
                    UNION ALL
                    SELECT 1 FROM stock_reservations r JOIN sales_order_items i ON i.id=r.sales_order_item_id
                    WHERE i.sales_order_id=:order AND (r.status='FULFILLED' OR EXISTS (
                        SELECT 1 FROM stock_reservation_operations op
                        WHERE op.reservation_id=r.id AND op.action='CONSUME'))
                )
                """).param("order", order).query(Boolean.class).single();
    }

    public record Allocation(long id, long lineId, long balanceId, long warehouseId, long locationId,
                             long productId, Long batchId, BigDecimal quantity, boolean supported) {}

    public List<Allocation> activeAllocations(long order) {
        return jdbc.sql("""
                SELECT r.id, i.id AS line_id, b.id AS balance_id, b.warehouse_id, b.location_id, b.product_id,
                       b.batch_id, r.quantity, (b.product_id=i.product_id AND r.product_id=i.product_id
                        AND r.expires_at IS NULL AND EXISTS (SELECT 1 FROM stock_reservation_operations op
                            WHERE op.reservation_id=r.id AND op.action='CREATE')) AS supported
                FROM sales_order_items i JOIN stock_reservations r ON r.sales_order_item_id=i.id
                JOIN stock_balances b ON b.id=r.stock_balance_id
                WHERE i.sales_order_id=:order AND r.status='ACTIVE' ORDER BY r.id
                """).param("order", order).query(Allocation.class).list();
    }

    public void lockAllocationCatalog(List<Allocation> rows) {
        var products = rows.stream().map(Allocation::productId).distinct().sorted().toList();
        if (!products.isEmpty()) {
            jdbc.sql("SELECT id FROM products WHERE id IN (:ids) ORDER BY id FOR UPDATE")
                    .param("ids", products).query(Long.class).list();
        }
        var batches = rows.stream().map(Allocation::batchId).filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (!batches.isEmpty()) {
            jdbc.sql("SELECT id FROM batches WHERE id IN (:ids) ORDER BY id FOR SHARE")
                    .param("ids", batches).query(Long.class).list();
        }
    }

    public void lockAllocationLocations(List<Allocation> rows) {
        var locations = rows.stream().map(Allocation::locationId).distinct().sorted().toList();
        if (!locations.isEmpty()) {
            jdbc.sql("SELECT id FROM locations WHERE id IN (:ids) ORDER BY id FOR UPDATE")
                    .param("ids", locations).query(Long.class).list();
        }
    }

    public void lockOrderLines(long order) {
        jdbc.sql("SELECT id FROM sales_order_items WHERE sales_order_id=:order ORDER BY id FOR UPDATE")
                .param("order", order).query(Long.class).list();
    }

    public void lockAllocationRows(long order, List<Allocation> rows) {
        if (rows.isEmpty()) {
            return;
        }
        lockOrderLines(order);
        jdbc.sql("""
                SELECT id FROM stock_balances WHERE id IN (:ids)
                ORDER BY warehouse_id,location_id,product_id,batch_id NULLS FIRST FOR UPDATE
                """).param("ids", rows.stream().map(Allocation::balanceId).distinct().toList()).query(Long.class).list();
        jdbc.sql("SELECT id FROM stock_reservations WHERE id IN (:ids) ORDER BY id FOR UPDATE")
                .param("ids", rows.stream().map(Allocation::id).toList()).query(Long.class).list();
    }

    public void saveLine(long order, Line line) {
        String sql = line.id() == 0 ? """
                INSERT INTO sales_order_items (sales_order_id,product_id,order_unit_id,base_unit_id,entered_quantity,
                    quantity,conversion_id,conversion_version,conversion_factor,conversion_direction,unit_price)
                VALUES (:order,:product,:unit,:base,:quantity,:baseQuantity,:conversion,:version,:factor,:direction,:price)
                """ : """
                UPDATE sales_order_items SET product_id=:product,order_unit_id=:unit,base_unit_id=:base,
                    entered_quantity=:quantity,quantity=:baseQuantity,conversion_id=:conversion,conversion_version=:version,
                    conversion_factor=:factor,conversion_direction=:direction,unit_price=:price
                WHERE id=:id AND sales_order_id=:order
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

    public boolean hasOperationalReference(long order, Collection<Long> lines) {
        return !lines.isEmpty() && jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM goods_issue_items
                               WHERE sales_order_id=:order AND sales_order_item_id IN (:lines)
                               UNION ALL SELECT 1 FROM stock_reservations WHERE sales_order_item_id IN (:lines))
                """).param("order", order).param("lines", lines).query(Boolean.class).single();
    }

    public boolean hasSourceReference(long order) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM goods_issues WHERE sales_order_id=:order
                               UNION ALL SELECT 1 FROM stock_reservations r
                               JOIN sales_order_items i ON i.id=r.sales_order_item_id WHERE i.sales_order_id=:order)
                """).param("order", order).query(Boolean.class).single();
    }

    public void deleteLines(long order, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM sales_order_items WHERE sales_order_id=:order AND id IN (:ids)")
                    .param("order", order).param("ids", ids).update();
        }
    }

    private static Header header(ResultSet rs, boolean financial) throws SQLException {
        return new Header(rs.getLong("id"), rs.getString("code"), DocumentStatus.valueOf(rs.getString("status")),
                rs.getLong("warehouse_id"), rs.getLong("customer_id"), rs.getObject("requested_delivery_on", LocalDate.class),
                rs.getString("note"), rs.getLong("version"), rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant(), financial ? rs.getString("currency") : null);
    }
}
