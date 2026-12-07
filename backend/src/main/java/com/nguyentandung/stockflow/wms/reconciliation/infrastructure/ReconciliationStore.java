package com.nguyentandung.stockflow.wms.reconciliation.infrastructure;

import com.nguyentandung.stockflow.wms.reconciliation.application.ReconciliationModels.Family;
import com.nguyentandung.stockflow.wms.reconciliation.application.ReconciliationModels.Movement;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ReconciliationStore {
    private static final String MOVEMENTS = """
            FROM stock_movements m
            LEFT JOIN stock_posting_evidence e ON e.movement_id=m.id
            WHERE m.ref_type=? AND m.ref_id=?
            """;
    private final JdbcClient jdbc;
    private final JdbcTemplate streaming;

    ReconciliationStore(JdbcClient jdbc, JdbcTemplate streaming) {
        this.jdbc = jdbc;
        this.streaming = streaming;
    }

    public record Header(boolean supported, DocumentStatus status, long version, long warehouse,
                         long destination, Long actor, OffsetDateTime updatedAt) {
        public List<Long> warehouses() {
            return warehouse == destination ? List.of(warehouse) : List.of(warehouse, destination);
        }
    }

    public record Terms(long id, long location, long destination, long product, Long batch, BigDecimal baseQuantity,
                        String direction, Snapshot snapshot, String costCurrency, BigDecimal approvedCost) {}
    public record Snapshot(Long enteredUnit, Long baseUnit, BigDecimal enteredQuantity, Long conversion,
                           Long conversionVersion, String direction, BigDecimal factor) {}
    public record Evidence(long id, long line, String type, long warehouse, long location, long product, Long batch,
                           BigDecimal quantity, String key, Long actor, Snapshot snapshot,
                           String currency, BigDecimal valueDelta, BigDecimal ledgerCost) {}
    public record Operation(String uuid, boolean metadataMatches, String receipt, boolean auditExists,
                            boolean auditMatches) {}

    public Optional<Header> header(Family family, long id, List<Long> scope) {
        String sql = switch (family) {
            case STOCK_TRANSFER -> """
                    SELECT supported_workflow,status,version,source_warehouse_id AS warehouse,
                        destination_warehouse_id AS destination,updated_by,updated_at
                    FROM stock_transfers WHERE id=:id AND source_warehouse_id IN (:scope)
                        AND destination_warehouse_id IN (:scope)
                    """;
            case STOCK_ADJUSTMENT -> """
                    SELECT supported_workflow,status,version,warehouse_id AS warehouse,warehouse_id AS destination,
                        updated_by,updated_at FROM stock_adjustments WHERE id=:id AND warehouse_id IN (:scope)
                    """;
        };
        return jdbc.sql(sql).param("id", id).param("scope", scope).query((r, i) -> new Header(
                r.getBoolean("supported_workflow"), DocumentStatus.valueOf(r.getString("status")), r.getLong("version"),
                r.getLong("warehouse"), r.getLong("destination"), r.getObject("updated_by", Long.class),
                r.getObject("updated_at", OffsetDateTime.class))).optional();
    }

    public List<Terms> lines(Family family, long id, boolean financial) {
        String sql = switch (family) {
            case STOCK_TRANSFER -> """
                    SELECT id,source_location_id AS location,destination_location_id AS destination,product_id,batch_id,
                        quantity AS base_quantity,NULL::text AS sign,NULL::text AS currency,NULL::numeric AS cost,
                        entered_unit_id,base_unit_id,entered_quantity,conversion_id,conversion_version,
                        conversion_direction,conversion_factor
                    FROM stock_transfer_items WHERE stock_transfer_id=:id ORDER BY id
                    """;
            case STOCK_ADJUSTMENT -> """
                    SELECT id,location_id AS location,location_id AS destination,product_id,batch_id,
                        base_quantity,direction AS sign,CASE WHEN :financial THEN currency END AS currency,
                        CASE WHEN :financial THEN positive_unit_cost END AS cost,
                        entered_unit_id,base_unit_id,entered_quantity,conversion_id,conversion_version,
                        conversion_direction,conversion_factor
                    FROM stock_adjustment_items WHERE stock_adjustment_id=:id ORDER BY id
                    """;
        };
        var query = jdbc.sql(sql).param("id", id);
        if (family == Family.STOCK_ADJUSTMENT) {
            query.param("financial", financial);
        }
        return query.query((r, i) -> new Terms(r.getLong("id"), r.getLong("location"), r.getLong("destination"),
                r.getLong("product_id"), r.getObject("batch_id", Long.class), r.getBigDecimal("base_quantity"),
                r.getString("sign"), new Snapshot(r.getObject("entered_unit_id", Long.class),
                        r.getObject("base_unit_id", Long.class), r.getBigDecimal("entered_quantity"),
                        r.getObject("conversion_id", Long.class), r.getObject("conversion_version", Long.class),
                        r.getString("conversion_direction"), r.getBigDecimal("conversion_factor")),
                r.getString("currency"), r.getBigDecimal("cost"))).list();
    }

    public Stream<Evidence> evidence(Family family, long id, boolean financial) {
        return streaming.queryForStream(connection -> {
            var statement = connection.prepareStatement("""
                SELECT m.id,m.ref_line_id,m.movement_type,m.warehouse_id,m.location_id,m.product_id,m.batch_id,
                    m.quantity,m.posting_key,m.created_by,e.movement_id,e.original_unit_id,e.base_unit_id,
                    e.original_quantity,e.conversion_id,e.conversion_version,e.direction,e.factor,
                    CASE WHEN ? THEN e.currency END AS currency,
                    CASE WHEN ? THEN e.value_delta END AS value_delta,
                    CASE WHEN ? THEN m.unit_cost END AS unit_cost
                """ + MOVEMENTS);
            statement.setFetchSize(256);
            statement.setBoolean(1, financial);
            statement.setBoolean(2, financial);
            statement.setBoolean(3, financial);
            statement.setString(4, family.name());
            statement.setLong(5, id);
            return statement;
        }, (r, i) -> new Evidence(r.getLong("id"), r.getLong("ref_line_id"), r.getString("movement_type"),
                        r.getLong("warehouse_id"), r.getLong("location_id"), r.getLong("product_id"),
                        r.getObject("batch_id", Long.class), r.getBigDecimal("quantity"), r.getString("posting_key"),
                        r.getObject("created_by", Long.class),
                        r.getObject("movement_id") == null ? null : new Snapshot(
                                r.getObject("original_unit_id", Long.class), r.getObject("base_unit_id", Long.class),
                                r.getBigDecimal("original_quantity"), r.getObject("conversion_id", Long.class),
                                r.getObject("conversion_version", Long.class), r.getString("direction"), r.getBigDecimal("factor")),
                        r.getString("currency"), r.getBigDecimal("value_delta"), r.getBigDecimal("unit_cost")));
    }

    public Optional<Operation> operation(Family family, long id) {
        String storage = switch (family) {
            case STOCK_TRANSFER -> """
                    SELECT p.*,h.version,h.updated_by,h.updated_at,
                        sha256(convert_to(concat_ws(chr(10),'stockflow.stock-transfer.post.v1',
                            h.source_warehouse_id,h.destination_warehouse_id,h.id,p.admitted_version),'UTF8')) AS digest
                    FROM stock_transfer_posting_operations p JOIN stock_transfers h ON h.id=p.transfer_id WHERE p.transfer_id=:id
                    """;
            case STOCK_ADJUSTMENT -> """
                    SELECT p.*,h.version,h.updated_by,h.updated_at,
                        sha256(convert_to(concat_ws(chr(10),'stockflow.stock-adjustment.post.v1',
                            h.warehouse_id,h.id,p.admitted_version),'UTF8')) AS digest
                    FROM stock_adjustment_posting_operations p JOIN stock_adjustments h ON h.id=p.adjustment_id WHERE p.adjustment_id=:id
                    """;
        };
        return jdbc.sql("""
                SELECT operation_uuid::text,
                    (canonical_version=1 AND posted_version::numeric=admitted_version::numeric+1
                        AND posted_version=version AND actor_id=updated_by AND posted_at=updated_at
                        AND request_sha256=digest) AS matches,
                    original_result::text,
                    EXISTS (SELECT 1 FROM audit_logs a WHERE a.entity_type=:family AND a.entity_id=:entity
                        AND a.action=:action) AS audit_exists,
                    EXISTS (SELECT 1 FROM audit_logs a WHERE a.entity_type=:family AND a.entity_id=:entity
                        AND a.action=:action AND a.actor_id=o.actor_id
                        AND a.after_values @> jsonb_build_object('operationId',o.operation_uuid,'version',o.posted_version))
                        AS audit_matches
                FROM (
                """ + storage + ") o").param("id", id).param("family", family.name())
                .param("entity", Long.toString(id)).param("action", family.name() + "_POSTED")
                .query((r, i) -> new Operation(r.getString(1), r.getBoolean(2), r.getString(3),
                        r.getBoolean(4), r.getBoolean(5))).optional();
    }

    public List<Movement> page(Family family, long id, Header header, long after, int limit) {
        return jdbc.sql("""
                SELECT id,ref_line_id,movement_type,warehouse_id,location_id,quantity,created_at
                FROM stock_movements WHERE ref_type=:family AND ref_id=:id AND warehouse_id IN (:warehouses)
                    AND id>:after ORDER BY id LIMIT :limit
                """).param("family", family.name()).param("id", id).param("warehouses", header.warehouses())
                .param("after", after).param("limit", limit)
                .query((r, i) -> new Movement(r.getLong(1), r.getLong(2), r.getString(3), r.getLong(4), r.getLong(5),
                        r.getBigDecimal(6), r.getObject(7, OffsetDateTime.class).toInstant())).list();
    }
}
