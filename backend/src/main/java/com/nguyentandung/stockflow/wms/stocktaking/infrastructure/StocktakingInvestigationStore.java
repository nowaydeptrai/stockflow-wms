package com.nguyentandung.stockflow.wms.stocktaking.infrastructure;

import com.nguyentandung.stockflow.wms.reconciliation.application.ReconciliationModels.Outcome;
import com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingInvestigation.Attempt;
import com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingInvestigation.Correction;
import com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingInvestigation.Header;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StocktakingInvestigationStore {
    private static final String OUTCOME = """
            CASE severity WHEN 2 THEN 'DISCREPANCY' WHEN 1 THEN 'INSUFFICIENT_EVIDENCE' ELSE 'VERIFIED' END
            """;
    private static final String ATTEMPTS = """
            SELECT c.*, r.reviewed_by, r.reviewed_at, r.variance,
                n.id IS NULL AS latest,
                CASE WHEN (p.session_id,p.warehouse_id,p.location_id,p.product_id,p.batch_id)
                          IS NOT DISTINCT FROM (c.session_id,c.warehouse_id,c.location_id,c.product_id,c.batch_id)
                          AND p.id<c.id THEN p.id END AS visible_previous,
                CASE
                    WHEN p.id IS NOT NULL
                         AND ((p.session_id,p.warehouse_id,p.location_id,p.product_id,p.batch_id)
                              IS DISTINCT FROM (c.session_id,c.warehouse_id,c.location_id,c.product_id,c.batch_id)
                              OR p.id>=c.id) THEN 2
                    WHEN r.coordinate_id IS NOT NULL AND (c.observed_at IS NULL
                         OR r.variance IS DISTINCT FROM c.observed_quantity-c.expected_quantity
                         OR r.reviewed_at<c.observed_at OR r.reviewed_by=s.created_by OR EXISTS (
                             SELECT 1 FROM stocktaking_coordinates a
                             WHERE a.session_id=c.session_id AND a.id<=c.id
                                 AND a.location_id=c.location_id AND a.product_id=c.product_id
                                 AND a.batch_id IS NOT DISTINCT FROM c.batch_id
                                 AND (a.opened_by=r.reviewed_by OR a.observed_by=r.reviewed_by))) THEN 2
                    WHEN (c.previous_coordinate_id IS NOT NULL AND p.id IS NULL)
                         OR c.observed_at IS NULL OR r.coordinate_id IS NULL THEN 1
                    ELSE 0 END AS severity
            FROM stocktaking_coordinates c JOIN stocktaking_sessions s ON s.id=c.session_id
            LEFT JOIN stocktaking_coordinates p ON p.id=c.previous_coordinate_id
            LEFT JOIN stocktaking_coordinates n ON n.previous_coordinate_id=c.id
                AND (n.session_id,n.warehouse_id,n.location_id,n.product_id,n.batch_id)
                    IS NOT DISTINCT FROM (c.session_id,c.warehouse_id,c.location_id,c.product_id,c.batch_id)
            LEFT JOIN stocktaking_variance_reviews r ON r.coordinate_id=c.id
            WHERE c.session_id=:session
            """;
    private static final String CORRECTIONS = """
            SELECT k.coordinate_id, k.operation_id, k.replaces_operation_id, k.adjustment_id,
                k.adjustment_line_id, k.admitted_version, k.created_by, k.created_at,
                a.status AS adjustment_status, a.cancelled_by, a.cancelled_at,
                a.warehouse_id=c.warehouse_id AS owned,
                i.stock_adjustment_id=a.id AND i.warehouse_id=c.warehouse_id AS line_owned,
                prior.coordinate_id=c.id AND previous.warehouse_id=c.warehouse_id AS prior_owned,
                CASE
                    WHEN (a.id IS NOT NULL AND (a.warehouse_id<>c.warehouse_id OR NOT a.supported_workflow))
                        OR (r.coordinate_id IS NOT NULL AND r.variance=0)
                        OR (i.id IS NOT NULL AND ((i.stock_adjustment_id,i.warehouse_id,i.location_id,i.product_id,i.batch_id)
                            IS DISTINCT FROM (k.adjustment_id,c.warehouse_id,c.location_id,c.product_id,c.batch_id)
                            OR i.entered_unit_id IS DISTINCT FROM c.base_unit_id
                            OR i.base_unit_id IS DISTINCT FROM c.base_unit_id
                            OR i.evidence_reference IS DISTINCT FROM 'STOCKTAKING:' || c.id))
                        OR (i.id IS NOT NULL AND r.variance IS NOT NULL AND
                            (i.base_quantity IS DISTINCT FROM abs(r.variance)
                            OR i.entered_quantity IS DISTINCT FROM abs(r.variance)
                            OR i.direction IS DISTINCT FROM CASE WHEN r.variance>0 THEN 'INCREASE' ELSE 'DECREASE' END))
                        OR (prior.operation_id IS NOT NULL AND (prior.coordinate_id<>c.id
                            OR previous.warehouse_id<>c.warehouse_id OR previous.status<>'CANCELLED'
                            OR prior.created_at>k.created_at))
                        OR (:closed='COMPLETED' AND a.status NOT IN ('CANCELLED','COMPLETED'))
                        OR (:closed='CANCELLED' AND a.status<>'CANCELLED') THEN 2
                    WHEN a.id IS NULL OR i.id IS NULL OR r.coordinate_id IS NULL
                         OR (k.replaces_operation_id IS NOT NULL AND
                             (prior.operation_id IS NULL OR previous.id IS NULL)) THEN 1
                    ELSE 0 END AS severity
            FROM stocktaking_coordinates c JOIN stocktaking_corrections k ON k.coordinate_id=c.id
            LEFT JOIN stocktaking_variance_reviews r ON r.coordinate_id=c.id
            LEFT JOIN stock_adjustments a ON a.id=k.adjustment_id
            LEFT JOIN stock_adjustment_items i ON i.id=k.adjustment_line_id
            LEFT JOIN stocktaking_corrections prior ON prior.operation_id=k.replaces_operation_id
            LEFT JOIN stock_adjustments previous ON previous.id=prior.adjustment_id
            WHERE c.session_id=:session
            """;
    /** Correlated correction evidence for a warehouse-scoped report session aliased as q. */
    public static String reportingCorrections() {
        return CORRECTIONS.replace(":session", "q.id").replace(":closed", "q.status")
                .replace("WHERE c.session_id=q.id", "WHERE c.session_id=q.id AND c.warehouse_id=q.warehouse_id"
                        + " AND a.warehouse_id=q.warehouse_id AND i.warehouse_id=q.warehouse_id");
    }

    private final JdbcClient jdbc;

    public StocktakingInvestigationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> header(long id, Collection<Long> scope) {
        return jdbc.sql("""
                SELECT s.id,s.warehouse_id,s.created_by,s.created_at,coalesce(x.status,'OPEN') AS status,
                    x.closed_by,x.closed_at
                FROM stocktaking_sessions s LEFT JOIN stocktaking_closures x ON x.session_id=s.id
                WHERE s.id=:session AND s.warehouse_id IN (:scope)
                """).param("session", id).param("scope", scope).query(Header.class).optional();
    }

    public Outcome observationOutcome(long id, boolean cancelled) {
        return jdbc.sql("WITH evidence AS (" + ATTEMPTS + "), aggregate AS ("
                + " SELECT coalesce(max(severity) FILTER (WHERE severity=2 OR (latest AND NOT :cancelled)),"
                + " CASE WHEN count(*)=0 THEN 1 ELSE 0 END) AS severity FROM evidence"
                + ") SELECT " + OUTCOME + " FROM aggregate")
                .param("session", id).param("cancelled", cancelled).query(Outcome.class).single();
    }

    public List<Attempt> attempts(long id, long after, int limit, boolean showExpected) {
        return attemptPage("", id, after, limit, showExpected).query(Attempt.class).list();
    }

    public List<String> explainAttempts(long id, long after, int limit) {
        return attemptPage("EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) ", id, after, limit, false)
                .query(String.class).list();
    }

    private JdbcClient.StatementSpec attemptPage(String prefix, long id, long after, int limit, boolean showExpected) {
        return jdbc.sql(prefix + "WITH evidence AS (" + ATTEMPTS + ") " + """
                SELECT id,visible_previous AS previous_coordinate_id,latest,location_id,product_id,batch_id,
                    base_unit_id,added_by,opened_at,opened_by,observed_at,observed_by,observed_quantity,
                    reviewed_by,reviewed_at,CASE WHEN :expected THEN expected_quantity END AS expected_quantity,
                    CASE WHEN :expected THEN variance END AS variance,
                """ + OUTCOME + " AS outcome FROM evidence WHERE id>:after ORDER BY id LIMIT :limit")
                .param("session", id).param("after", after).param("limit", limit).param("expected", showExpected);
    }

    public Outcome correctionOutcome(long id, String status) {
        return jdbc.sql("WITH evidence AS (" + CORRECTIONS + "), aggregate AS (" + """
                SELECT greatest(coalesce(max(severity),0), CASE WHEN :closed<>'CANCELLED' AND EXISTS (
                    SELECT 1 FROM stocktaking_coordinates c
                    JOIN stocktaking_variance_reviews r ON r.coordinate_id=c.id
                    WHERE c.session_id=:session AND r.variance<>0
                        AND NOT EXISTS (SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=c.id)
                        AND NOT EXISTS (SELECT 1 FROM evidence e WHERE e.coordinate_id=c.id
                            AND e.adjustment_status<>'CANCELLED' AND e.severity=0)
                ) THEN 1 ELSE 0 END) AS severity FROM evidence
                ) SELECT
                """ + OUTCOME + " FROM aggregate")
                .param("session", id).param("closed", status).query(Outcome.class).single();
    }

    public record CorrectionRow(long coordinateId, UUID operationId, UUID replacesOperationId,
                                Long adjustmentId, Long adjustmentLineId, Long admittedVersion, Long createdBy,
                                OffsetDateTime createdAt, String adjustmentStatus, Long cancelledBy,
                                OffsetDateTime cancelledAt, boolean includePaths, Outcome outcome) {
        public Correction event() {
            String reconciliation = null;
            String movements = null;
            if (includePaths && adjustmentId != null) {
                reconciliation = "/api/v1/stock-adjustments/" + adjustmentId + "/reconciliation";
                movements = "/api/v1/inventory/movements?sourceType=STOCK_ADJUSTMENT&sourceId=" + adjustmentId;
            }
            return new Correction(coordinateId, operationId, replacesOperationId, adjustmentId, adjustmentLineId,
                    admittedVersion, createdBy, createdAt, adjustmentStatus, cancelledBy, cancelledAt, reconciliation,
                    movements, outcome);
        }
    }

    public List<CorrectionRow> corrections(long id, String status, long after, int limit, boolean includePaths) {
        return jdbc.sql("WITH evidence AS (" + CORRECTIONS + ") " + """
                SELECT coordinate_id,
                    CASE WHEN owned THEN operation_id END AS operation_id,
                    CASE WHEN owned AND prior_owned THEN replaces_operation_id END AS replaces_operation_id,
                    CASE WHEN owned THEN adjustment_id END AS adjustment_id,
                    CASE WHEN owned AND line_owned THEN adjustment_line_id END AS adjustment_line_id,
                    CASE WHEN owned THEN admitted_version END AS admitted_version,
                    CASE WHEN owned THEN created_by END AS created_by,
                    CASE WHEN owned THEN created_at END AS created_at,
                    CASE WHEN owned THEN adjustment_status END AS adjustment_status,
                    CASE WHEN owned THEN cancelled_by END AS cancelled_by,
                    CASE WHEN owned THEN cancelled_at END AS cancelled_at,
                    :paths AS include_paths,
                """ + OUTCOME + " AS outcome FROM evidence WHERE owned AND adjustment_id>:after ORDER BY adjustment_id LIMIT :limit")
                .param("session", id).param("closed", status).param("after", after)
                .param("limit", limit).param("paths", includePaths).query(CorrectionRow.class).list();
    }


}
