package com.nguyentandung.stockflow.wms.issuing.infrastructure;

import static com.nguyentandung.stockflow.wms.issuing.application.GoodsIssueModels.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class GoodsIssueStore {
    private static final Map<String, String> SORT = Map.of(
            "createdAt,asc", "created_at ASC, id ASC", "createdAt,desc", "created_at DESC, id DESC",
            "code,asc", "code ASC, id ASC", "code,desc", "code DESC, id DESC",
            "status,asc", "status ASC, id ASC", "status,desc", "status DESC, id DESC");

    private final JdbcClient jdbc;

    GoodsIssueStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public static boolean validSort(String sort) {
        return SORT.containsKey(sort);
    }

    public Page page(Collection<Long> scope, Filter filter) {
        if (scope.isEmpty()) {
            return new Page(List.of(), filter.page(), filter.size(), 0);
        }
        String from = """
                FROM goods_issues WHERE warehouse_id IN (:scope)
                  AND (:warehouse::bigint IS NULL OR warehouse_id=:warehouse)
                  AND (:source::bigint IS NULL OR sales_order_id=:source)
                  AND (:customer::bigint IS NULL OR customer_id=:customer)
                  AND (:status::varchar IS NULL OR status=:status)
                  AND (:code::varchar IS NULL OR code=:code)
                  AND (:after::timestamptz IS NULL OR created_at>=:after)
                  AND (:before::timestamptz IS NULL OR created_at<:before)
                """;
        long count = filters("SELECT count(*) " + from, scope, filter).query(Long.class).single();
        var rows = filters("SELECT * " + from + " ORDER BY " + SORT.get(filter.sort()) + " LIMIT :limit OFFSET :offset",
                scope, filter).param("limit", filter.size()).param("offset", (long) filter.page() * filter.size())
                .query(Header.class).list();
        return new Page(rows, filter.page(), filter.size(), count);
    }

    private JdbcClient.StatementSpec filters(String sql, Collection<Long> scope, Filter f) {
        return jdbc.sql(sql).param("scope", scope).param("warehouse", f.warehouseId())
                .param("source", f.salesOrderId()).param("customer", f.customerId())
                .param("status", f.status() == null ? null : f.status().name()).param("code", f.code())
                .param("after", utc(f.createdFrom())).param("before", utc(f.createdBefore()));
    }

    public Optional<Header> header(long id, Collection<Long> scope, boolean lock) {
        if (scope.isEmpty()) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT * FROM goods_issues WHERE id=:id AND warehouse_id IN (:scope)" + (lock ? " FOR UPDATE" : ""))
                .param("id", id).param("scope", scope).query(Header.class).optional();
    }

    public List<Line> lines(long id, boolean lock) {
        return jdbc.sql("""
                SELECT id,sales_order_item_id,product_id,location_id,batch_id,quantity,reservation_id,live_claim,
                       entered_unit_id,base_unit_id,entered_quantity,conversion_id,conversion_version,
                       conversion_factor,conversion_direction
                FROM goods_issue_items WHERE goods_issue_id=:id ORDER BY id
                """ + (lock ? " FOR UPDATE" : "")).param("id", id).query((rs, index) -> line(rs)).list();
    }

    private Line line(ResultSet row) throws SQLException {
        var quantity = row.getBigDecimal("quantity");
        var unit = row.getObject("entered_unit_id", Long.class);
        Snapshot snapshot = unit == null ? null : new Snapshot(unit, row.getLong("base_unit_id"),
                row.getBigDecimal("entered_quantity"), quantity, row.getObject("conversion_id", Long.class),
                row.getObject("conversion_version", Long.class), row.getBigDecimal("conversion_factor"),
                row.getString("conversion_direction"));
        return new Line(row.getLong("id"), row.getObject("sales_order_item_id", Long.class), row.getLong("product_id"),
                row.getLong("location_id"), row.getObject("batch_id", Long.class), quantity,
                row.getObject("reservation_id", Long.class), row.getBoolean("live_claim"), snapshot);
    }

    public Optional<Long> insert(String code, long order, long warehouse, long customer, Instant issued,
                                 String note, long actor) {
        return jdbc.sql("""
                INSERT INTO goods_issues(code, sales_order_id, warehouse_id, customer_id, issued_at, note,
                                        created_by, updated_by, trusted_claims)
                VALUES (:code,:order,:warehouse,:customer,:issued,:note,:actor,:actor,true)
                ON CONFLICT (code) DO NOTHING RETURNING id
                """).param("code", code).param("order", order).param("warehouse", warehouse).param("customer", customer)
                .param("issued", utc(issued)).param("note", note).param("actor", actor).query(Long.class).optional();
    }

    public long nextNumber(int year) {
        return jdbc.sql("SELECT next_document_number('GOODS_ISSUE',:year)")
                .param("year", year).query(Long.class).single();
    }

    public void update(Header previous, Instant issued, String note, String status, long actor) {
        jdbc.sql("""
                UPDATE goods_issues SET issued_at=:issued,note=:note,status=:status,version=version+1,
                        updated_at=now(),updated_by=:actor WHERE id=:id AND version=:version
                """).param("issued", utc(issued)).param("note", note).param("status", status).param("actor", actor)
                .param("id", previous.id()).param("version", previous.version()).update();
    }

    public void remove(long issueId, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM goods_issue_items WHERE goods_issue_id=:issue AND id IN (:ids)")
                    .param("issue", issueId).param("ids", ids).update();
        }
    }

    public void save(long issue, long order, long warehouse, Line line) {
        String sql = line.id() == 0 ? """
                INSERT INTO goods_issue_items(goods_issue_id,sales_order_id,warehouse_id,sales_order_item_id,
                    product_id,location_id,batch_id,reservation_id,live_claim,unit_cost,quantity,entered_unit_id,
                    base_unit_id,entered_quantity,conversion_id,conversion_version,conversion_factor,conversion_direction)
                VALUES (:issue,:order,:warehouse,:source,:product,:location,:batch,:reservation,true,0,:quantity,
                       :unit,:base,:entered,:conversion,:conversionVersion,:factor,:direction)
                """ : """
                UPDATE goods_issue_items SET warehouse_id=:warehouse,sales_order_id=:order,sales_order_item_id=:source,
                    product_id=:product,location_id=:location,batch_id=:batch,reservation_id=:reservation,
                    quantity=:quantity,entered_unit_id=:unit,base_unit_id=:base,entered_quantity=:entered,
                    conversion_id=:conversion,conversion_version=:conversionVersion,conversion_factor=:factor,
                    conversion_direction=:direction WHERE id=:id AND goods_issue_id=:issue
                """;
        var s = line.conversion();
        var command = jdbc.sql(sql).param("issue", issue).param("order", order).param("warehouse", warehouse)
                .param("source", line.salesOrderLineId()).param("product", line.productId())
                .param("location", line.locationId()).param("batch", line.batchId())
                .param("reservation", line.reservationId()).param("quantity", line.baseQuantity())
                .param("unit", s.enteredUnitId()).param("base", s.baseUnitId()).param("entered", s.enteredQuantity())
                .param("conversion", s.conversionId()).param("conversionVersion", s.conversionVersion())
                .param("factor", s.factor()).param("direction", s.direction());
        if (line.id() != 0) {
            command.param("id", line.id());
        }
        command.update();
    }

    public void lockBalances(Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("""
                    SELECT id FROM stock_balances WHERE id IN (:ids)
                    ORDER BY warehouse_id,location_id,product_id,batch_id NULLS FIRST FOR UPDATE
                    """)
                    .param("ids", ids).query(Long.class).list();
        }
    }

    public void lockReservations(Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("SELECT id FROM stock_reservations WHERE id IN (:ids) ORDER BY id FOR UPDATE")
                    .param("ids", ids).query(Long.class).list();
        }
    }

    public boolean eligibleLocation(long id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM locations WHERE id=:id AND status='ACTIVE' AND deleted_at IS NULL)")
                .param("id", id).query(Boolean.class).single();
    }

    public boolean eligibleBatch(long id) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM batches WHERE id=:id AND expires_on IS NULL)
                """).param("id", id).query(Boolean.class).single();
    }

    public boolean hasPosting(long id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM stock_movements WHERE ref_type='GOODS_ISSUE' AND ref_id=:id)")
                .param("id", id).query(Boolean.class).single();
    }

    public boolean redeemed(UUID id) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM audit_logs WHERE entity_type='GOODS_ISSUE_PRESELECTION' AND entity_id=:id)
                """).param("id", id.toString()).query(Boolean.class).single();
    }

    private static OffsetDateTime utc(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
