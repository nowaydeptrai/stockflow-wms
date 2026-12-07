package com.nguyentandung.stockflow.wms.adjustment.infrastructure;

import static com.nguyentandung.stockflow.wms.adjustment.application.StockAdjustmentModels.*;

import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StockAdjustmentDraftStore {
    private static final String SCOPED = """
            FROM stock_adjustments WHERE supported_workflow
              AND warehouse_id IN (:scope)
            """;
    private final JdbcClient jdbc;

    StockAdjustmentDraftStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Document> document(long id, List<Long> scope, boolean lock) {
        return jdbc.sql("SELECT * " + SCOPED + " AND id=:id" + (lock ? " FOR UPDATE" : ""))
                .param("scope", scope).param("id", id).query((row, index) -> document(row)).optional();
    }

    public Page list(Filter filter, List<Long> scope, String order) {
        String where = SCOPED + """
                AND (:warehouse::bigint IS NULL OR warehouse_id=:warehouse)
                AND (:status::varchar IS NULL OR status=:status)
                AND (:code::varchar IS NULL OR code=:code)
                """;
        long total = filtered("SELECT count(*) " + where, scope, filter).query(Long.class).single();
        var items = filtered("SELECT * " + where + " ORDER BY " + order + " LIMIT :limit OFFSET :offset", scope, filter)
                .param("limit", filter.size()).param("offset", (long) filter.page() * filter.size())
                .query((row, index) -> document(row)).list();
        return new Page(items, filter.page(), filter.size(), total);
    }

    private JdbcClient.StatementSpec filtered(String sql, List<Long> scope, Filter filter) {
        return jdbc.sql(sql).param("scope", scope).param("warehouse", filter.warehouseId())
                .param("status", filter.status() == null ? null : filter.status().name()).param("code", filter.code());
    }

    private static Document document(ResultSet row) throws SQLException {
        return new Document(row.getLong("id"), row.getString("code"), DocumentStatus.valueOf(row.getString("status")),
                row.getLong("version"), row.getTimestamp("created_at").toInstant(), row.getTimestamp("updated_at").toInstant(),
                row.getObject("document_date", LocalDate.class), row.getString("note"),
                row.getLong("warehouse_id"), row.getString("reason"), row.getLong("created_by"),
                row.getObject("submitted_by", Long.class), instant(row, "submitted_at"),
                row.getObject("approved_by", Long.class), instant(row, "approved_at"),
                row.getObject("cancelled_by", Long.class), instant(row, "cancelled_at"), row.getString("cancellation_reason"));
    }

    private static java.time.Instant instant(ResultSet row, String column) throws SQLException {
        var timestamp = row.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }

    public List<Line> lines(long document) {
        return jdbc.sql("SELECT * FROM stock_adjustment_items WHERE stock_adjustment_id=:id ORDER BY id")
                .param("id", document).query((row, index) -> new Line(row.getLong("id"),
                        row.getLong("location_id"),
                        row.getLong("product_id"), row.getObject("batch_id", Long.class),
                        row.getLong("entered_unit_id"), row.getBigDecimal("entered_quantity"),
                        row.getLong("base_unit_id"), row.getBigDecimal("base_quantity"),
                        new Conversion(row.getObject("conversion_id", Long.class), row.getObject("conversion_version", Long.class),
                                row.getString("conversion_direction"), row.getBigDecimal("conversion_factor")),
                        Direction.valueOf(row.getString("direction")), row.getString("evidence_reference"),
                        row.getString("currency") == null ? null : new Financial(row.getString("currency"),
                                row.getBigDecimal("positive_unit_cost")))).list();
    }

    public Optional<String> pinnedCurrency() {
        return jdbc.sql("SELECT currency FROM inventory_valuation_currency WHERE singleton").query(String.class).optional();
    }

    public long nextNumber(int year) {
        return jdbc.sql("SELECT next_document_number('STOCK_ADJUSTMENT', :year)").param("year", year).query(Long.class).single();
    }

    public Optional<Long> insert(String code, Create request, long actor) {
        return jdbc.sql("""
                INSERT INTO stock_adjustments (code, warehouse_id, document_date,
                    note, reason, supported_workflow, created_by, updated_by)
                VALUES (:code, :warehouse, :date, :note, :reason, true, :actor, :actor)
                ON CONFLICT (code) DO NOTHING RETURNING id
                """).param("code", code).param("warehouse", request.warehouseId()).param("date", request.documentDate())
                .param("note", request.note()).param("reason", request.reason().strip()).param("actor", actor).query(Long.class).optional();
    }

    public void update(long id, LocalDate date, String note, String reason, long actor) {
        jdbc.sql("""
                UPDATE stock_adjustments SET document_date=:date, note=:note, reason=:reason, updated_at=now(),
                updated_by=:actor, version=version+1 WHERE id=:id
                """).param("id", id).param("date", date).param("note", note).param("reason", reason).param("actor", actor).update();
    }

    public void deleteLines(long document, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM stock_adjustment_items WHERE stock_adjustment_id=:document AND id IN (:ids)")
                    .param("document", document).param("ids", ids).update();
        }
    }

    public void transition(long id, DocumentStatus next, long actor, String reason) {
        String evidence = switch (next) {
            case PENDING_APPROVAL -> "submitted_by=:actor, submitted_at=statement_timestamp()";
            case CONFIRMED -> "approved_by=:actor, approved_at=statement_timestamp()";
            case CANCELLED -> "cancelled_by=:actor, cancelled_at=statement_timestamp(), cancellation_reason=:reason";
            default -> throw new IllegalArgumentException("Unsupported adjustment transition");
        };
        var update = jdbc.sql("UPDATE stock_adjustments SET status=:status, updated_by=:actor, "
                + "updated_at=statement_timestamp(), version=version+1, " + evidence + " WHERE id=:id")
                .param("id", id).param("status", next.name()).param("actor", actor);
        if (next == DocumentStatus.CANCELLED) {
            update.param("reason", reason);
        }
        update.update();
    }

    public record PostingOperation(long document, long admittedVersion, byte[] digest, String receipt) {}

    public Optional<PostingOperation> operation(UUID key) {
        return jdbc.sql("""
                SELECT adjustment_id, admitted_version, request_sha256, original_result::text
                FROM stock_adjustment_posting_operations WHERE operation_uuid=:key
                """).param("key", key).query((row, index) -> new PostingOperation(
                row.getLong(1), row.getLong(2), row.getBytes(3), row.getString(4))).optional();
    }

    public Optional<String> completePosting(long id, long version, long actor, UUID key, byte[] digest) {
        jdbc.sql("""
                UPDATE stock_adjustments SET status='COMPLETED', version=version+1,
                    updated_by=:actor, updated_at=statement_timestamp() WHERE id=:id
                """).param("id", id).param("actor", actor).update();
        return jdbc.sql("""
                INSERT INTO stock_adjustment_posting_operations (adjustment_id, operation_uuid, canonical_version,
                    admitted_version, posted_version, request_sha256, actor_id, posted_at, original_result)
                SELECT id, :key, 1, :version, version, :digest, updated_by, updated_at, adjustment_posting_receipt(id, :key)
                FROM stock_adjustments WHERE id=:id
                ON CONFLICT DO NOTHING RETURNING original_result::text
                """).param("id", id).param("version", version).param("key", key).param("digest", digest)
                .query(String.class).optional();
    }

    public void saveLine(Document document, Line line) {
        String sql = line.id() == 0 ? """
                INSERT INTO stock_adjustment_items (stock_adjustment_id, warehouse_id, location_id, product_id,
                    batch_id, entered_unit_id, entered_quantity, base_unit_id, base_quantity, conversion_id,
                    conversion_version, conversion_direction, conversion_factor, direction, evidence_reference,
                    positive_unit_cost, currency)
                VALUES (:document,:warehouse,:location,:product,:batch,:enteredUnit,:entered,:baseUnit,:quantity,
                    :conversion,:conversionVersion,:conversionDirection,:factor,:direction,:evidence,:cost,:currency)
                """ : """
                UPDATE stock_adjustment_items SET location_id=:location, product_id=:product, batch_id=:batch,
                    entered_unit_id=:enteredUnit, entered_quantity=:entered, base_unit_id=:baseUnit,
                    base_quantity=:quantity, conversion_id=:conversion, conversion_version=:conversionVersion,
                    conversion_direction=:conversionDirection, conversion_factor=:factor, direction=:direction,
                    evidence_reference=:evidence, positive_unit_cost=:cost, currency=:currency
                WHERE stock_adjustment_id=:document AND id=:line
                """;
        var conversion = line.conversion();
        var financial = line.financial();
        var statement = jdbc.sql(sql).param("document", document.id()).param("location", line.locationId())
                .param("product", line.productId()).param("batch", line.batchId()).param("enteredUnit", line.enteredUnitId())
                .param("entered", line.enteredQuantity()).param("baseUnit", line.baseUnitId())
                .param("quantity", line.baseQuantity()).param("conversion", conversion.id())
                .param("conversionVersion", conversion.version()).param("conversionDirection", conversion.direction())
                .param("factor", conversion.factor()).param("direction", line.direction().name())
                .param("evidence", line.evidenceReference()).param("cost", financial == null ? null : financial.positiveUnitCost())
                .param("currency", financial == null ? null : financial.currency());
        if (line.id() == 0) {
            statement.param("warehouse", document.warehouseId());
        } else {
            statement.param("line", line.id());
        }
        statement.update();
    }
}
