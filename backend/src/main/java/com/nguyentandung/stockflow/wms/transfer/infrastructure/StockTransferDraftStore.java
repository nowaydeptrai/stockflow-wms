package com.nguyentandung.stockflow.wms.transfer.infrastructure;

import static com.nguyentandung.stockflow.wms.transfer.application.StockTransferModels.*;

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
public class StockTransferDraftStore {
    private static final String SCOPED = """
            FROM stock_transfers WHERE supported_workflow
              AND source_warehouse_id IN (:scope) AND destination_warehouse_id IN (:scope)
            """;
    private final JdbcClient jdbc;

    StockTransferDraftStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Document> document(long id, List<Long> scope, boolean lock) {
        return jdbc.sql("SELECT * " + SCOPED + " AND id=:id" + (lock ? " FOR UPDATE" : ""))
                .param("scope", scope).param("id", id).query((row, index) -> document(row)).optional();
    }

    public Page list(Filter filter, List<Long> scope, String order) {
        String where = SCOPED + """
                AND (:source::bigint IS NULL OR source_warehouse_id=:source)
                AND (:destination::bigint IS NULL OR destination_warehouse_id=:destination)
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
        return jdbc.sql(sql).param("scope", scope).param("source", filter.sourceWarehouseId())
                .param("destination", filter.destinationWarehouseId())
                .param("status", filter.status() == null ? null : filter.status().name()).param("code", filter.code());
    }

    private static Document document(ResultSet row) throws SQLException {
        return new Document(row.getLong("id"), row.getString("code"), DocumentStatus.valueOf(row.getString("status")),
                row.getLong("version"), row.getTimestamp("created_at").toInstant(), row.getTimestamp("updated_at").toInstant(),
                row.getObject("document_date", LocalDate.class), row.getString("note"),
                row.getLong("source_warehouse_id"), row.getLong("destination_warehouse_id"), row.getLong("created_by"),
                row.getObject("submitted_by", Long.class), instant(row, "submitted_at"),
                row.getObject("approved_by", Long.class), instant(row, "approved_at"),
                row.getObject("cancelled_by", Long.class), instant(row, "cancelled_at"), row.getString("cancellation_reason"));
    }

    private static java.time.Instant instant(ResultSet row, String column) throws SQLException {
        var timestamp = row.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }

    public List<Line> lines(long document) {
        return jdbc.sql("SELECT * FROM stock_transfer_items WHERE stock_transfer_id=:id ORDER BY id")
                .param("id", document).query((row, index) -> new Line(row.getLong("id"),
                        row.getLong("source_location_id"), row.getLong("destination_location_id"),
                        row.getLong("product_id"), row.getObject("batch_id", Long.class),
                        row.getLong("entered_unit_id"), row.getBigDecimal("entered_quantity"),
                        row.getLong("base_unit_id"), row.getBigDecimal("quantity"),
                        new Conversion(row.getObject("conversion_id", Long.class), row.getObject("conversion_version", Long.class),
                                row.getString("conversion_direction"), row.getBigDecimal("conversion_factor")))).list();
    }

    public long nextNumber(int year) {
        return jdbc.sql("SELECT next_document_number('STOCK_TRANSFER', :year)").param("year", year).query(Long.class).single();
    }

    public Optional<Long> insert(String code, Create request, long actor) {
        return jdbc.sql("""
                INSERT INTO stock_transfers (code, source_warehouse_id, destination_warehouse_id, document_date,
                    note, supported_workflow, created_by, updated_by)
                VALUES (:code, :source, :destination, :date, :note, true, :actor, :actor)
                ON CONFLICT (code) DO NOTHING RETURNING id
                """).param("code", code).param("source", request.sourceWarehouseId())
                .param("destination", request.destinationWarehouseId()).param("date", request.documentDate())
                .param("note", request.note()).param("actor", actor).query(Long.class).optional();
    }

    public void update(long id, LocalDate date, String note, long actor) {
        jdbc.sql("""
                UPDATE stock_transfers SET document_date=:date, note=:note, updated_at=now(),
                updated_by=:actor, version=version+1 WHERE id=:id
                """).param("id", id).param("date", date).param("note", note).param("actor", actor).update();
    }

    public void deleteLines(long document, Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM stock_transfer_items WHERE stock_transfer_id=:document AND id IN (:ids)")
                    .param("document", document).param("ids", ids).update();
        }
    }

    public void transition(long id, DocumentStatus next, long actor, String reason) {
        String evidence = switch (next) {
            case PENDING_APPROVAL -> "submitted_by=:actor, submitted_at=statement_timestamp()";
            case CONFIRMED -> "approved_by=:actor, approved_at=statement_timestamp()";
            case CANCELLED -> "cancelled_by=:actor, cancelled_at=statement_timestamp(), cancellation_reason=:reason";
            default -> throw new IllegalArgumentException("Unsupported transfer transition");
        };
        var update = jdbc.sql("UPDATE stock_transfers SET status=:status, updated_by=:actor, "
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
                SELECT transfer_id, admitted_version, request_sha256, original_result::text
                FROM stock_transfer_posting_operations WHERE operation_uuid=:key
                """).param("key", key).query((row, index) -> new PostingOperation(
                row.getLong(1), row.getLong(2), row.getBytes(3), row.getString(4))).optional();
    }

    public Optional<String> completePosting(long id, long version, long actor, UUID key, byte[] digest) {
        jdbc.sql("""
                UPDATE stock_transfers SET status='COMPLETED', version=version+1,
                    updated_by=:actor, updated_at=statement_timestamp() WHERE id=:id
                """).param("id", id).param("actor", actor).update();
        return jdbc.sql("""
                INSERT INTO stock_transfer_posting_operations (transfer_id, operation_uuid, canonical_version,
                    admitted_version, posted_version, request_sha256, actor_id, posted_at, original_result)
                SELECT id, :key, 1, :version, version, :digest, updated_by, updated_at, transfer_posting_receipt(id, :key)
                FROM stock_transfers WHERE id=:id
                ON CONFLICT DO NOTHING RETURNING original_result::text
                """).param("id", id).param("version", version).param("key", key).param("digest", digest)
                .query(String.class).optional();
    }

    public void saveLine(Document document, Line line) {
        String sql = line.id() == 0 ? """
                INSERT INTO stock_transfer_items (stock_transfer_id, source_warehouse_id, destination_warehouse_id,
                    source_location_id, destination_location_id, product_id, batch_id, entered_unit_id,
                    entered_quantity, base_unit_id, quantity, conversion_id, conversion_version,
                    conversion_direction, conversion_factor)
                VALUES (:document,:sourceWarehouse,:destinationWarehouse,:source,:destination,:product,:batch,
                    :enteredUnit,:entered,:baseUnit,:quantity,:conversion,:conversionVersion,:direction,:factor)
                """ : """
                UPDATE stock_transfer_items SET source_location_id=:source, destination_location_id=:destination,
                    product_id=:product, batch_id=:batch, entered_unit_id=:enteredUnit, entered_quantity=:entered,
                    base_unit_id=:baseUnit, quantity=:quantity, conversion_id=:conversion,
                    conversion_version=:conversionVersion, conversion_direction=:direction, conversion_factor=:factor
                WHERE stock_transfer_id=:document AND id=:line
                """;
        var conversion = line.conversion();
        var statement = jdbc.sql(sql).param("document", document.id()).param("source", line.sourceLocationId())
                .param("destination", line.destinationLocationId()).param("product", line.productId())
                .param("batch", line.batchId()).param("enteredUnit", line.enteredUnitId())
                .param("entered", line.enteredQuantity()).param("baseUnit", line.baseUnitId())
                .param("quantity", line.baseQuantity()).param("conversion", conversion.id())
                .param("conversionVersion", conversion.version()).param("direction", conversion.direction())
                .param("factor", conversion.factor());
        if (line.id() == 0) {
            statement.param("sourceWarehouse", document.sourceWarehouseId())
                    .param("destinationWarehouse", document.destinationWarehouseId());
        } else {
            statement.param("line", line.id());
        }
        statement.update();
    }
}
