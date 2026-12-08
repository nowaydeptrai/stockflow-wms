package com.nguyentandung.stockflow.wms.reporting.infrastructure;

import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportModels.*;
import com.nguyentandung.stockflow.wms.reporting.application.DashboardModels.Queue;
import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportRequest;
import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportRequest.Group;
import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest.Key;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore.Entry;
import com.nguyentandung.stockflow.wms.stocktaking.infrastructure.StocktakingInvestigationStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OperationsReportStore {
    private static final String BALANCES = """
            SELECT b.warehouse_id,b.product_id,p.base_unit_id,b.batch_id,
                   CASE WHEN p.deleted_at IS NOT NULL THEN 'DELETED' ELSE p.status END AS product_status,
                   b.quantity_on_hand,b.quantity_reserved
            FROM stock_balances b JOIN products p ON p.id=b.product_id
            WHERE b.warehouse_id IN (:scope)
            """;
    private static final String SUM_BALANCES = """
            sum(quantity_on_hand) AS physical,sum(quantity_reserved) AS reserved,
            sum(quantity_on_hand-quantity_reserved) AS available
            """;
    private static final String OBSERVATION = """
            CASE WHEN observed_at IS NOT NULL AND observed_quantity=0 THEN 'COUNTED_ZERO'
                 WHEN observed_at IS NOT NULL THEN 'COUNTED'
                 WHEN opened_at IS NOT NULL AND transaction_timestamp()>opened_at+interval '5 minutes' THEN 'EXPIRED'
                 ELSE 'UNCOUNTED' END
            """;
    private static final String CORRECTION_COUNTS = """
            SELECT e.coordinate_id,
                count(*) FILTER (WHERE e.severity=0 AND e.adjustment_status NOT IN ('CANCELLED','COMPLETED')) AS pending,
                count(*) FILTER (WHERE e.severity=0 AND e.adjustment_status='COMPLETED') AS completed,
                count(*) FILTER (WHERE e.severity=0 AND e.adjustment_status='CANCELLED') AS cancelled,
                count(*) FILTER (WHERE e.severity=0 AND e.replaces_operation_id IS NOT NULL) AS replaced,
                count(*) FILTER (WHERE e.severity<>0) AS unverified
            FROM sessions q CROSS JOIN LATERAL (%s) e
            WHERE e.owned AND e.line_owned
            GROUP BY e.coordinate_id
            """;
    private final JdbcClient jdbc;

    public OperationsReportStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Entry<Warehouse>> warehouses(OperationsReportRequest r, List<Long> scope, Key key, boolean locations, int limit) {
        var query = new Query(scope);
        query.sql.append("WITH balances AS (").append(BALANCES);
        query.and("b.product_id=:product", "product", r.product());
        query.sql.append("), ");
        boolean product = r.group() == Group.PRODUCT;
        if (product) {
            query.sql.append("""
                    rows AS (SELECT warehouse_id AS k1,product_id AS k2,base_unit_id AS k3,product_status,
                    """ + SUM_BALANCES + """
                    FROM balances GROUP BY warehouse_id,product_id,base_unit_id,product_status
                    """);
        } else {
            query.sql.append("""
                    stocked AS (
                        SELECT warehouse_id,count(DISTINCT product_id) FILTER (WHERE quantity_on_hand>0) AS stocked
                        FROM balances GROUP BY warehouse_id
                    ), rows AS (
                        SELECT w.id AS k1,0::bigint AS k2,0::bigint AS k3,coalesce(s.stocked,0) AS stocked,
                    """);
            if (locations) {
                query.sql.append("""
                        (SELECT count(*) FROM locations l WHERE l.warehouse_id=w.id) AS locations,
                        (SELECT count(*) FROM locations l WHERE l.warehouse_id=w.id
                            AND (l.status<>'ACTIVE' OR l.deleted_at IS NOT NULL)) AS inactive_locations
                        """);
            } else {
                query.sql.append("NULL::bigint AS locations,NULL::bigint AS inactive_locations");
            }
            query.sql.append(" FROM warehouses w LEFT JOIN stocked s ON s.warehouse_id=w.id WHERE w.id IN (:scope)");
        }
        query.sql.append(") SELECT * FROM rows");
        return query.page(key,limit).query((rs, n) -> {
            var rowKey = key(rs);
            Warehouse row = product
                    ? new Warehouse(rowKey.first(), rowKey.second(), rowKey.third(), rs.getString("product_status"),
                            null, null, null, rs.getBigDecimal("physical"), rs.getBigDecimal("reserved"), rs.getBigDecimal("available"))
                    : new Warehouse(rowKey.first(), null, null, null, nullableLong(rs, "locations"),
                            nullableLong(rs, "inactive_locations"), rs.getLong("stocked"), null, null, null);
            return new Entry<>(rowKey, row);
        }).list();
    }

    public List<Entry<Batch>> batches(OperationsReportRequest r, List<Long> scope, Key key, LocalDate date, int limit) {
        var query = batchFacts(scope,date,r.horizon(),r.product(),r.batch());
        query.sql.append(", rows AS (SELECT * FROM classified WHERE true");
        if (!r.includeZero()) query.sql.append(" AND physical>0");
        query.and("expiry_status=:expiry", "expiry", r.expiry() == null ? null : r.expiry().name());
        query.sql.append(") SELECT * FROM rows");
        return query.page(key,limit).query((rs, n) -> {
            var rowKey = key(rs);
            var physical = rs.getBigDecimal("physical");
            return new Entry<>(rowKey, new Batch(rowKey.first(), rowKey.second(), rs.getLong("base_unit_id"),
                    rowKey.third(), rs.getString("product_status"), date, rs.getObject("expires_on", LocalDate.class),
                    rs.getString("expiry_status"), physical.signum() == 0, physical, rs.getBigDecimal("reserved"),
                    rs.getBigDecimal("available")));
        }).list();
    }

    public List<Entry<Count>> counts(OperationsReportRequest r, List<Long> scope, Key key, int limit) {
        var query = countFacts(r,scope);
        query.sql.append(", rows AS (");
        boolean detail = r.group() == Group.COORDINATE;
        query.sql.append(detail ? """
                SELECT warehouse_id AS k1,session_id AS k2,id AS k3,facts.*
                FROM facts WHERE latest
                """ : progress(r.group() == Group.SESSION)).append(") SELECT * FROM rows");
        return query.page(key,limit).query((rs, n) -> {
            var rowKey = key(rs);
            var corrections = r.corrections() ? new Corrections(rs.getLong("pending"), rs.getLong("completed"),
                    rs.getLong("cancelled"), rs.getLong("replaced"), detail ? (rs.getBoolean("outstanding") ? 1 : 0)
                    : rs.getLong("outstanding"), rs.getLong("unverified")) : null;
            if (detail) {
                var variance = r.variance() ? rs.getBigDecimal("variance") : null;
                String varianceStatus = null;
                if (r.variance()) {
                    if (rs.getBoolean("stale")) varianceStatus = "STALE";
                    else if (variance != null) varianceStatus = variance.signum() == 0 ? "ZERO" : "NONZERO";
                    else if (rs.getBigDecimal("observed_quantity") != null) varianceStatus = "UNREVIEWED";
                }
                return new Entry<>(rowKey, new Count(rowKey.first(), rowKey.second(), rs.getString("mode"), rs.getString("status"),
                        rowKey.third(), rs.getLong("location_id"), rs.getLong("product_id"), rs.getLong("base_unit_id"),
                        nullableLong(rs, "batch_id"), rs.getString("observation"), rs.getBigDecimal("observed_quantity"),
                        r.variance() ? nullableLong(rs, "previous_coordinate_id") : null,
                        r.variance() ? rs.getBigDecimal("expected_quantity") : null, variance, varianceStatus, null, null, corrections));
            }
            var progress = new Progress(rs.getLong("sessions"), rs.getLong("open_sessions"), rs.getLong("completed_sessions"),
                    rs.getLong("cancelled_sessions"), rs.getLong("coordinates"), rs.getLong("observed"), rs.getLong("counted_zero"),
                    rs.getLong("uncounted"), rs.getLong("expired"));
            var variance = r.variance() ? new Variance(rs.getLong("prior_attempts"), rs.getLong("stale"),
                    rs.getLong("unreviewed"), rs.getLong("zero"), rs.getLong("nonzero")) : null;
            return new Entry<>(rowKey, new Count(rowKey.first(), nullableLong(rs, "session_id"), rs.getString("mode"),
                    rs.getString("status"), null, null, null, null, null, null, null, null, null, null, null,
                    progress, variance, corrections));
        }).list();
    }

    private Query batchFacts(List<Long> scope,LocalDate date,int horizon,Long product,Long batch) {
        var query = new Query(scope);
        query.add("today", date);
        query.add("through", date.plusDays(horizon));
        query.sql.append("WITH balances AS (").append(BALANCES).append(" AND b.batch_id IS NOT NULL");
        query.and("b.product_id=:product", "product", product);
        query.and("b.batch_id=:batch", "batch", batch);
        query.sql.append("""
                ), totals AS (
                    SELECT warehouse_id AS k1,product_id AS k2,batch_id AS k3,base_unit_id,product_status,
                """ + SUM_BALANCES + """
                    FROM balances GROUP BY warehouse_id,product_id,batch_id,base_unit_id,product_status
                ), classified AS (
                    SELECT t.*,b.expires_on,CASE WHEN b.expires_on IS NULL THEN 'UNDATED'
                        WHEN b.expires_on<:today THEN 'EXPIRED' WHEN b.expires_on<=:through THEN 'EXPIRING'
                        ELSE 'OUTSIDE_HORIZON' END AS expiry_status
                    FROM totals t JOIN batches b ON b.id=t.k3 AND b.product_id=t.k2
                )
                """);
        return query;
    }

    private Query countFacts(OperationsReportRequest r,List<Long> scope) {
        var query = new Query(scope);
        query.sql.append("""
                WITH sessions AS MATERIALIZED (
                    SELECT s.id,s.warehouse_id,s.mode,coalesce(x.status,'OPEN') AS status
                    FROM stocktaking_sessions s LEFT JOIN stocktaking_closures x ON x.session_id=s.id
                    WHERE s.warehouse_id IN (:scope)
                """);
        query.and("s.id=:session", "session", r.session());
        query.and("s.mode=:mode", "mode", r.mode() == null ? null : r.mode().name());
        query.and("coalesce(x.status,'OPEN')=:status", "status", r.status() == null ? null : r.status().name());
        query.sql.append("), ");
        if (r.corrections()) {
            query.sql.append("corrections AS (").append(CORRECTION_COUNTS.formatted(
                    StocktakingInvestigationStore.reportingCorrections())).append("), ");
        }
        query.sql.append("""
                attempts AS (
                    SELECT q.id AS session_id,q.warehouse_id,q.mode,q.status,c.id,c.location_id,c.product_id,c.base_unit_id,
                           c.batch_id,c.opened_at,c.observed_at,c.observed_quantity,
                           (c.id IS NOT NULL AND NOT EXISTS (
                               SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=c.id
                                 AND (n.session_id,n.warehouse_id,n.location_id,n.product_id,n.batch_id)
                                     IS NOT DISTINCT FROM (c.session_id,c.warehouse_id,c.location_id,c.product_id,c.batch_id)
                           )) AS latest,
                """);
        if (r.variance() || r.corrections()) {
            query.sql.append("""
                    c.expected_quantity,c.previous_coordinate_id,v.variance,
                    (q.status='OPEN' AND c.observed_at IS NOT NULL AND
                        NOT stocktaking_observation_current(c.id)) AS stale
                    """);
        } else {
            query.sql.append("NULL::numeric AS expected_quantity,NULL::bigint AS previous_coordinate_id,"
                    + "NULL::numeric AS variance,false AS stale");
        }
        if (r.corrections()) {
            query.sql.append("""
                    ,coalesce(k.pending,0) AS pending,coalesce(k.completed,0) AS completed,
                     coalesce(k.cancelled,0) AS cancelled,coalesce(k.replaced,0) AS replaced,
                     coalesce(k.unverified,0) AS unverified
                    """);
        } else {
            query.sql.append(",0 AS pending,0 AS completed,0 AS cancelled,0 AS replaced,0 AS unverified ");
        }
        query.sql.append("""
                FROM sessions q LEFT JOIN stocktaking_coordinates c ON (c.session_id,c.warehouse_id)=(q.id,q.warehouse_id)
                """);
        if (r.variance() || r.corrections()) {
            query.sql.append(" LEFT JOIN stocktaking_variance_reviews v ON v.coordinate_id=c.id");
        }
        if (r.corrections()) query.sql.append(" LEFT JOIN corrections k ON k.coordinate_id=c.id");
        query.sql.append("""
                ), facts AS (
                    SELECT *,
                """ + OBSERVATION + """
                    AS observation,
                    (latest AND status='OPEN' AND NOT stale AND variance<>0 AND completed=0) AS outstanding
                    FROM attempts
                )
                """);
        return query;
    }

    public record ExpiryTotals(long expired, long expiring, long outsideHorizon, long undated) {}

    public ExpiryTotals dashboardExpiry(List<Long> scope, LocalDate date, int horizon) {
        var query = batchFacts(scope,date,horizon,null,null);
        query.sql.append("""
                SELECT count(DISTINCT k3) FILTER (WHERE expiry_status='EXPIRED') AS expired,
                    count(DISTINCT k3) FILTER (WHERE expiry_status='EXPIRING') AS expiring,
                    count(DISTINCT k3) FILTER (WHERE expiry_status='OUTSIDE_HORIZON') AS outside_horizon,
                    count(DISTINCT k3) FILTER (WHERE expiry_status='UNDATED') AS undated
                FROM classified WHERE physical>0
                """);
        return jdbc.sql(query.sql.toString()).params(query.args).query(ExpiryTotals.class).single();
    }

    public record CountTotals(long openSessions, long coordinates, long observed, long countedZero, long uncounted,
                              long pending, long outstanding, long unverified) {}

    public CountTotals dashboardStocktaking(List<Long> scope, boolean corrections) {
        var request = new OperationsReportRequest(OperationsReportRequest.Kind.STOCKTAKING,Group.WAREHOUSE,
                null,null,null,null,null,OperationsReportRequest.Status.OPEN,null,null,false,false,corrections,1,null);
        var query = countFacts(request,scope);
        query.sql.append(progress(false).replace("warehouse_id AS k1,0::bigint AS k2,0::bigint AS k3,",
                "0::bigint AS k1,0::bigint AS k2,0::bigint AS k3,").replace("FROM facts GROUP BY warehouse_id","FROM facts"));
        return jdbc.sql(query.sql.toString()).params(query.args).query((rs,n) -> new CountTotals(rs.getLong("open_sessions"),
                rs.getLong("coordinates"),rs.getLong("observed"),rs.getLong("counted_zero"),rs.getLong("uncounted"),
                rs.getLong("pending"),rs.getLong("outstanding"),rs.getLong("unverified"))).single();
    }

    public Queue dashboardQueue(List<Long> selected, List<Long> scope, boolean transfers) {
        String owned = transfers ? "source_warehouse_id IN (:scope) AND destination_warehouse_id IN (:scope)"
                + " AND (source_warehouse_id IN (:selected) OR destination_warehouse_id IN (:selected))"
                : "warehouse_id IN (:selected)";
        String table = transfers ? "stock_transfers" : "stock_adjustments";
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE status='DRAFT') AS draft,
                       count(*) FILTER (WHERE status='PENDING_APPROVAL') AS pending_approval,
                       count(*) FILTER (WHERE status='CONFIRMED') AS confirmed
                FROM
                """ + table + " WHERE supported_workflow AND status IN ('DRAFT','PENDING_APPROVAL','CONFIRMED') AND "+owned)
                .param("selected",selected).param("scope",scope).query(Queue.class).single();
    }


    private static String progress(boolean session) {
        return """
                SELECT warehouse_id AS k1,%1$s AS k2,0::bigint AS k3,
                    %2$s AS session_id,%3$s AS mode,%4$s AS status,
                    count(DISTINCT session_id) AS sessions,
                    count(DISTINCT session_id) FILTER (WHERE status='OPEN') AS open_sessions,
                    count(DISTINCT session_id) FILTER (WHERE status='COMPLETED') AS completed_sessions,
                    count(DISTINCT session_id) FILTER (WHERE status='CANCELLED') AS cancelled_sessions,
                    count(*) FILTER (WHERE latest) AS coordinates,
                    count(*) FILTER (WHERE latest AND observed_at IS NOT NULL) AS observed,
                    count(*) FILTER (WHERE latest AND observation='COUNTED_ZERO') AS counted_zero,
                    count(*) FILTER (WHERE latest AND observed_at IS NULL) AS uncounted,
                    count(*) FILTER (WHERE latest AND observation='EXPIRED') AS expired,
                    count(*) FILTER (WHERE id IS NOT NULL AND NOT latest) AS prior_attempts,
                    count(*) FILTER (WHERE latest AND stale) AS stale,
                    count(*) FILTER (WHERE latest AND NOT stale AND observed_at IS NOT NULL AND variance IS NULL) AS unreviewed,
                    count(*) FILTER (WHERE latest AND NOT stale AND variance=0) AS zero,
                    count(*) FILTER (WHERE latest AND NOT stale AND variance<>0) AS nonzero,
                    sum(pending) AS pending,sum(completed) AS completed,sum(cancelled) AS cancelled,
                    sum(replaced) AS replaced,sum(unverified) AS unverified,count(*) FILTER (WHERE outstanding) AS outstanding
                FROM facts GROUP BY warehouse_id%5$s
                """.formatted(session ? "session_id" : "0::bigint", session ? "session_id" : "NULL::bigint",
                session ? "mode" : "NULL::text", session ? "status" : "NULL::text", session ? ",session_id,mode,status" : "");
    }

    private static Long nullableLong(ResultSet rs, String field) throws SQLException {
        return rs.getObject(field, Long.class);
    }

    private static Key key(ResultSet rs) throws SQLException {
        return new Key(rs.getLong("k1"), rs.getLong("k2"), rs.getLong("k3"));
    }

    private final class Query {
        private final StringBuilder sql = new StringBuilder();
        private final Map<String, Object> args = new LinkedHashMap<>();

        Query(List<Long> scope) {
            add("scope", scope);
        }

        void add(String key, Object value) {
            args.put(key, value);
        }

        void and(String condition, String key, Object value) {
            if (value != null) {
                sql.append(" AND ").append(condition);
                add(key, value);
            }
        }

        JdbcClient.StatementSpec page(Key key,int limit) {
            return jdbc.sql(ReportQueryPage.finish(sql,args,key,limit,false)).params(args);
        }
    }
}
