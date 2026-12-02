package com.nguyentandung.stockflow.wms.receiving.infrastructure;

import static com.nguyentandung.stockflow.wms.receiving.application.ReceiptPostingModels.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class ReceiptPostingStore {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    ReceiptPostingStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record Operation(UUID uuid, long admittedVersion, int canonicalVersion, byte[] requestDigest,
                            byte[] contextDigest, long postedVersion, Instant postedAt, Original original) {}

    public Optional<Operation> operation(long receipt) {
        return jdbc.sql("SELECT * FROM goods_receipt_posting_operations WHERE receipt_id=:receipt")
                .param("receipt", receipt).query((rs, n) -> new Operation(rs.getObject("operation_uuid", UUID.class),
                        rs.getLong("admitted_version"), rs.getInt("canonical_version"), rs.getBytes("request_sha256"),
                        rs.getBytes("context_sha256"), rs.getLong("posted_version"),
                        rs.getObject("posted_at", OffsetDateTime.class).toInstant(),
                        json.readValue(rs.getString("original_result"), Original.class))).optional();
    }

    public boolean operationUsed(UUID uuid) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM goods_receipt_posting_operations WHERE operation_uuid=:uuid)")
                .param("uuid", uuid).query(Boolean.class).single();
    }

    public Optional<Instant> append(long receipt, Request request, int format, byte[] requestDigest, byte[] contextDigest,
                                    Original result) {
        return jdbc.sql("""
                INSERT INTO goods_receipt_posting_operations
                   (receipt_id,operation_uuid,admitted_version,canonical_version,request_sha256,
                    context_sha256,posted_at,posted_version,original_result)
                VALUES (:receipt,:uuid,:version,:format,:request,:context,clock_timestamp(),:postedVersion,CAST(:result AS jsonb))
                ON CONFLICT DO NOTHING RETURNING posted_at
                """).param("receipt", receipt).param("uuid", request.operationId()).param("version", request.version())
                .param("format", format).param("request", requestDigest).param("context", contextDigest)
                .param("postedVersion", Math.addExact(request.version(), 1))
                .param("result", json.writeValueAsString(result))
                .query(OffsetDateTime.class).optional().map(OffsetDateTime::toInstant);
    }

    public void lockOrderLines(long order) {
        jdbc.sql("SELECT id FROM purchase_order_items WHERE purchase_order_id=:order ORDER BY id FOR UPDATE")
                .param("order", order).query(Long.class).list();
    }

    public void lockCatalog(Collection<Long> products, long supplier, Collection<Long> batches) {
        lockRows("SELECT id FROM products WHERE id IN (:ids) ORDER BY id FOR UPDATE", products);
        jdbc.sql("SELECT id FROM suppliers WHERE id=:supplier FOR SHARE").param("supplier", supplier)
                .query(Long.class).single();
        lockRows("SELECT id FROM batches WHERE id IN (:ids) ORDER BY id FOR SHARE", batches);
    }

    public void lockLocations(Collection<Long> locations) {
        lockRows("SELECT id FROM locations WHERE id IN (:ids) ORDER BY id FOR UPDATE", locations);
    }

    private void lockRows(String sql, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql(sql).param("ids", ids).query(Long.class).list();
        }
    }

    public void lockReceiptLines(long receipt) {
        jdbc.sql("SELECT id FROM goods_receipt_items WHERE goods_receipt_id=:receipt ORDER BY id FOR UPDATE")
                .param("receipt", receipt).query(Long.class).list();
    }

    public List<PostedLine> verifiedLines(long receipt, boolean financial) {
        return jdbc.sql("""
                SELECT i.id, i.purchase_order_item_id, m.id AS movement, e.base_unit_id, m.quantity,
                       m.unit_cost, e.value_delta
                FROM goods_receipts r JOIN goods_receipt_items i ON i.goods_receipt_id=r.id
                JOIN stock_movements m ON m.ref_type='GOODS_RECEIPT' AND m.ref_id=r.id AND m.ref_line_id=i.id
                JOIN stock_posting_evidence e ON e.movement_id=m.id
                WHERE r.id=:receipt AND m.movement_type='RECEIPT'
                  AND m.posting_key='GOODS_RECEIPT:' || r.id || ':' || i.id || ':RECEIPT'
                  AND m.warehouse_id=i.warehouse_id AND m.product_id=i.product_id AND m.location_id=i.location_id
                  AND m.batch_id IS NOT DISTINCT FROM i.batch_id AND m.quantity=i.quantity AND m.unit_cost=i.unit_cost
                  AND e.original_quantity=i.entered_quantity AND e.original_unit_id=i.entered_unit_id
                  AND e.base_unit_id=i.base_unit_id AND e.conversion_id IS NOT DISTINCT FROM i.conversion_id
                  AND e.conversion_version IS NOT DISTINCT FROM i.conversion_version AND e.factor=i.conversion_factor
                  AND e.direction=i.conversion_direction AND e.currency=r.currency AND e.value_delta=i.quantity*i.unit_cost
                ORDER BY i.id
                """).param("receipt", receipt).query((rs, n) -> new PostedLine(rs.getLong("id"),
                rs.getLong("purchase_order_item_id"), rs.getLong("movement"), rs.getLong("base_unit_id"),
                rs.getBigDecimal("quantity"), financial ? rs.getBigDecimal("unit_cost") : null,
                financial ? rs.getBigDecimal("value_delta") : null)).list();
    }
}
