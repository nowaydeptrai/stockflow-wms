package com.nguyentandung.stockflow.wms.reporting.infrastructure;

import static com.nguyentandung.stockflow.wms.reporting.application.InventoryReportModels.*;

import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest;
import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest.Group;
import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest.Key;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class InventoryReportStore {
    public record Entry<T>(Key key, T data) {}
    private final JdbcClient jdbc;

    public InventoryReportStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void limitExecution() {
        limitExecution(false);
    }

    public void limitExecution(boolean export) {
        jdbc.sql(export ? "SET LOCAL statement_timeout = '10s'" : "SET LOCAL statement_timeout = '5s'").update();
    }

    public boolean locationVisible(long location, List<Long> scope, Long warehouse) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM locations WHERE id=:id AND warehouse_id IN (:scope))
                """).param("id", location).param("scope", warehouse == null ? scope : List.of(warehouse))
                .query(Boolean.class).single();
    }

    public boolean batchVisible(long batch, List<Long> scope, ReportRequest request) {
        String table = "stock_balances";
        var q = new Criteria(request, scope);
        q.add(" AND f.batch_id=:batch", "batch", batch);
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM " + table + " f JOIN products p ON p.id=f.product_id " + q.where + ")")
                .params(q.args).query(Boolean.class).single();
    }

    public List<Entry<Quantity>> quantities(ReportRequest request, List<Long> scope, Key cursor, int limit) {
        var q = new Criteria(request, scope);
        q.add(" AND p.category_id=:category", "category", request.category());
        q.coordinates(request);
        String grouped = quantityFacts(q);
        String filter = request.availability() == null ? "" :
                request.availability() == ReportRequest.Availability.AVAILABLE ? " WHERE available>0" : " WHERE available<=0";
        String global = request.group() == Group.WAREHOUSE ? """
                SELECT warehouse_id AS k1,0::bigint AS k2,0::bigint AS k3,warehouse_id,
                    NULL::bigint AS product_id,NULL::bigint AS base_unit_id,NULL::numeric AS physical,
                    NULL::numeric AS reserved,NULL::numeric AS available,
                    count(*) FILTER (WHERE physical>0) AS stocked,
                    CASE WHEN bool_or(available<0) THEN 'DISCREPANCY' ELSE 'VERIFIED' END AS evidence
                FROM filtered GROUP BY warehouse_id
                """ : """
                SELECT warehouse_id AS k1,product_id AS k2,base_unit_id AS k3,filtered.*,NULL::bigint AS stocked,
                    CASE WHEN available<0 THEN 'DISCREPANCY' ELSE 'VERIFIED' END AS evidence FROM filtered
                """;
        return page("WITH grouped AS (" + grouped + "), filtered AS (SELECT * FROM grouped" + filter + "), rows AS ("
                + global + ")", q, cursor, limit, false).query((rs, n) -> new Entry<>(key(rs),
                new Quantity(rs.getLong("warehouse_id"), lng(rs,"product_id"), lng(rs,"base_unit_id"),
                        rs.getBigDecimal("physical"),rs.getBigDecimal("reserved"),rs.getBigDecimal("available"),
                        lng(rs,"stocked"),rs.getString("evidence")))).list();
    }

    public List<Entry<Valuation>> valuations(ReportRequest request, List<Long> scope, Key cursor, int limit) {
        var q = new Criteria(request, scope);
        String raw = valuationFacts(q) + ",";
        String grouped = request.group() == Group.WAREHOUSE ? """
                SELECT warehouse_id, NULL::bigint AS product_id,NULL::numeric AS physical,
                    sum(inventory_value) AS inventory_value,NULL::numeric AS average,
                    count(*) FILTER (WHERE missing) AS missing,count(*) FILTER (WHERE mismatch) AS mismatch
                FROM facts GROUP BY warehouse_id
                """ : """
                SELECT warehouse_id,product_id,physical_quantity AS physical,inventory_value,
                    CASE WHEN physical_quantity=0 THEN 0 ELSE round(inventory_value/physical_quantity,6) END AS average,
                    missing::int AS missing,mismatch::int AS mismatch FROM facts
                """;
        return page(raw + " grouped AS (" + grouped + "), rows AS (SELECT warehouse_id AS k1,"
                + "coalesce(product_id,0) AS k2,0::bigint AS k3,grouped.* FROM grouped)", q, cursor, limit, false)
                .query((rs,n) -> {
                    long missing = rs.getLong("missing");
                    long mismatch = rs.getLong("mismatch");
                    boolean valid = missing == 0 && mismatch == 0;
                    return new Entry<>(key(rs), new Valuation(rs.getLong("warehouse_id"),lng(rs,"product_id"),
                            rs.getBigDecimal("physical"),valid ? decimal(rs,"inventory_value") : null,
                            valid ? decimal(rs,"average") : null, "VND",missing,mismatch,
                            mismatch > 0 ? "DISCREPANCY" : missing > 0 ? "ABSENT" : "VERIFIED"));
                }).list();
    }

    public List<Entry<Movement>> movements(ReportRequest request, List<Long> scope, Key cursor, List<String> grants, int limit) {
        var q = movementCriteria(request, scope, grants);
        boolean detail = request.group() == Group.DETAIL;
        boolean products = request.group() == Group.PRODUCT;
        String evidence = movementFacts(request,q,grants) + ", rows AS (";
        String projection = detail ? """
                SELECT (extract(epoch FROM created_at)*1000000)::bigint AS k1,id AS k2,0::bigint AS k3,
                    warehouse_id,product_id,base_unit_id,id AS visible_id,location_id,batch_id,movement_type,created_at,
                    CASE WHEN source_visible THEN ref_type END AS source_type,
                    CASE WHEN source_visible THEN ref_id END AS source_id,
                    CASE WHEN source_visible THEN ref_line_id END AS source_line_id,
                    1::bigint AS movement_count,CASE WHEN severity=0 THEN quantity END AS signed_quantity,severity,
                    CASE WHEN finance_state='VERIFIED' THEN value_delta END AS value_delta,finance_state
                FROM facts
                """ : groupedMovements(products);
        return page(evidence + projection + ")",q,cursor,limit,detail).query((rs,n) -> {
            int severity = rs.getInt("severity");
            String finance = rs.getString("finance_state");
            return new Entry<>(key(rs), new Movement(rs.getLong("warehouse_id"),lng(rs,"product_id"),lng(rs,"base_unit_id"),
                    lng(rs,"visible_id"),lng(rs,"location_id"),lng(rs,"batch_id"),rs.getString("movement_type"),
                    rs.getObject("created_at",java.time.OffsetDateTime.class),rs.getString("source_type"),
                    lng(rs,"source_id"),lng(rs,"source_line_id"),rs.getLong("movement_count"),rs.getBigDecimal("signed_quantity"),
                    severity==2 ? "DISCREPANCY" : severity==1 ? "UNSUPPORTED" : "VERIFIED",
                    decimal(rs,"value_delta"), "VERIFIED".equals(finance) ? "VND" : null,finance));
        }).list();
    }

    private static String quantityFacts(Criteria q) {
        return """
                SELECT f.warehouse_id,f.product_id,p.base_unit_id,sum(f.quantity_on_hand) AS physical,
                       sum(f.quantity_reserved) AS reserved,sum(f.quantity_on_hand-f.quantity_reserved) AS available
                FROM stock_balances f JOIN products p ON p.id=f.product_id
                """ + q.where + " GROUP BY f.warehouse_id,f.product_id,p.base_unit_id";
    }

    private static String valuationFacts(Criteria q) {
        return """
                WITH balances AS (
                    SELECT f.warehouse_id,f.product_id,sum(f.quantity_on_hand) AS physical FROM stock_balances f
                    JOIN products p ON p.id=f.product_id %1$s GROUP BY f.warehouse_id,f.product_id
                ), pools AS (
                    SELECT f.* FROM inventory_valuations f JOIN products p ON p.id=f.product_id %1$s
                ), facts AS (
                    SELECT warehouse_id,product_id,v.physical_quantity,v.inventory_value,
                           (v.product_id IS NULL) AS missing,
                           (v.product_id IS NOT NULL AND v.physical_quantity<>coalesce(b.physical,0)) AS mismatch
                    FROM balances b FULL JOIN pools v USING (warehouse_id,product_id)
                )
                """.formatted(q.where);
    }

    private static String movementFacts(ReportRequest request, Criteria q, List<String> grants) {
        String financial = request.financial() ? """
                , CASE WHEN source_visible AND (ref_type NOT IN ('GOODS_RECEIPT','PURCHASE_ORDER') OR :purchaseCost)
                       THEN CASE WHEN movement_id IS NULL THEN 'UNSUPPORTED'
                            WHEN severity=2 OR (value_delta<>0 AND sign(value_delta)<>sign(quantity))
                            THEN 'DISCREPANCY' ELSE 'VERIFIED' END END AS finance_state
                """ : ", NULL::text AS finance_state";
        if (request.financial()) {
            q.args.put("purchaseCost", grants.contains("PURCHASE_COST_READ"));
        }
        return """
                WITH admitted AS (
                    SELECT f.*, e.movement_id,e.base_unit_id,
                        CASE WHEN e.movement_id IS NULL THEN 1
                             WHEN abs(f.quantity)<>round(CASE WHEN e.direction='RECIPROCAL'
                                 THEN e.original_quantity/e.factor ELSE e.original_quantity*e.factor END,6) THEN 2
                             ELSE 0 END AS severity,
                        CASE f.ref_type
                            WHEN 'STOCK_TRANSFER' THEN :transferRead AND t.id IS NOT NULL
                            WHEN 'STOCK_ADJUSTMENT' THEN :adjustmentRead AND EXISTS (SELECT 1 FROM stock_adjustments d
                                WHERE d.id=f.ref_id AND d.warehouse_id=f.warehouse_id)
                            WHEN 'GOODS_RECEIPT' THEN :receiptRead AND EXISTS (SELECT 1 FROM goods_receipts d
                                WHERE d.id=f.ref_id AND d.warehouse_id=f.warehouse_id)
                            WHEN 'GOODS_ISSUE' THEN :issueRead AND EXISTS (SELECT 1 FROM goods_issues d
                                WHERE d.id=f.ref_id AND d.warehouse_id=f.warehouse_id)
                            WHEN 'PURCHASE_ORDER' THEN :purchaseRead AND EXISTS (SELECT 1 FROM purchase_orders d
                                WHERE d.id=f.ref_id AND d.warehouse_id=f.warehouse_id)
                            WHEN 'SALES_ORDER' THEN :salesRead AND EXISTS (SELECT 1 FROM sales_orders d
                                WHERE d.id=f.ref_id AND d.warehouse_id=f.warehouse_id)
                            ELSE false END AS source_visible
                """ + (request.financial() ? ", e.value_delta " : ", NULL::numeric AS value_delta ") + """
                    FROM stock_movements f
                    LEFT JOIN stock_posting_evidence e ON e.movement_id=f.id
                    LEFT JOIN stock_transfers t ON f.ref_type='STOCK_TRANSFER' AND t.id=f.ref_id
                """ + q.where + """
                ), facts AS (SELECT admitted.*
                """ + financial + " FROM admitted) ";
    }

    public record InventoryTotals(long stocked, long available, long zeroAvailable) {}

    public InventoryTotals dashboardQuantities(List<Long> scope) {
        var criteria = new Criteria(new ReportRequest(ReportRequest.Kind.QUANTITIES,Group.WAREHOUSE,null,null,null,null,
                null,null,null,null,null,null,null,false,1,null),scope);
        return jdbc.sql("WITH warehouse_quantities AS (" + quantityFacts(criteria) + "), quantities AS (" + """
                    SELECT product_id,sum(physical) AS physical,sum(available) AS available
                    FROM warehouse_quantities GROUP BY product_id
                )
                SELECT count(*) FILTER (WHERE physical>0) AS stocked,
                    count(*) FILTER (WHERE available>0) AS available,
                    count(*) FILTER (WHERE available=0) AS zero_available
                FROM quantities
                """).params(criteria.args).query(InventoryTotals.class).single();
    }

    public record ValuationTotal(String amount, long missing, long mismatch) {}

    public ValuationTotal dashboardValuation(List<Long> scope) {
        var criteria = new Criteria(new ReportRequest(ReportRequest.Kind.VALUATIONS,Group.WAREHOUSE,null,null,null,null,
                null,null,null,null,null,null,null,false,1,null),scope);
        return jdbc.sql(valuationFacts(criteria) + """
                SELECT coalesce(sum(inventory_value),0) AS amount,
                    count(*) FILTER (WHERE missing) AS missing,count(*) FILTER (WHERE mismatch) AS mismatch
                FROM facts
                """).params(criteria.args).query((rs,n) -> new ValuationTotal(decimal(rs,"amount"),
                rs.getLong("missing"),rs.getLong("mismatch"))).single();
    }

    public record MovementTrend(java.time.LocalDate bucket, String type, long movements, long valued, int severity,
                                java.math.BigDecimal value) {}

    public List<MovementTrend> dashboardMovements(ReportRequest request, List<Long> scope, List<String> grants, String unit) {
        var criteria = movementCriteria(request,scope,grants);
        criteria.args.put("bucket",unit);
        return jdbc.sql(movementFacts(request,criteria,grants) + """
                SELECT date_trunc(:bucket, created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket_start,
                    movement_type,count(*) AS movements,count(finance_state) AS valued,
                    coalesce(max(CASE finance_state WHEN 'DISCREPANCY' THEN 2 WHEN 'UNSUPPORTED' THEN 1 ELSE 0 END),0) AS severity,
                    coalesce(sum(value_delta) FILTER (WHERE finance_state='VERIFIED'),0) AS amount
                FROM facts GROUP BY bucket_start,movement_type ORDER BY bucket_start,movement_type
                """).params(criteria.args).query((rs,n) -> new MovementTrend(rs.getObject("bucket_start",java.time.LocalDate.class),
                rs.getString("movement_type"),rs.getLong("movements"),rs.getLong("valued"),rs.getInt("severity"),
                rs.getBigDecimal("amount"))).list();
    }


    private static String groupedMovements(boolean products) {
        String product = products ? "product_id" : "NULL::bigint";
        String unit = products ? "base_unit_id" : "NULL::bigint";
        String quantity = products ? "CASE WHEN max(severity)=0 THEN sum(quantity) END" : "NULL::numeric";
        return """
                SELECT warehouse_id AS k1,coalesce(%1$s,0) AS k2,coalesce(%2$s,0) AS k3,
                    warehouse_id,%1$s AS product_id,%2$s AS base_unit_id,NULL::bigint AS visible_id,
                    NULL::bigint AS location_id,NULL::bigint AS batch_id,NULL::text AS movement_type,
                    NULL::timestamptz AS created_at,NULL::text AS source_type,NULL::bigint AS source_id,
                    NULL::bigint AS source_line_id,count(*) AS movement_count,%3$s AS signed_quantity,max(severity) AS severity,
                    CASE WHEN bool_and(finance_state='VERIFIED') AND count(finance_state)=count(*) THEN sum(value_delta) END AS value_delta,
                    CASE WHEN count(finance_state)<>count(*) THEN NULL
                         WHEN bool_or(finance_state='DISCREPANCY') THEN 'DISCREPANCY'
                         WHEN bool_or(finance_state='UNSUPPORTED') THEN 'UNSUPPORTED' ELSE 'VERIFIED' END AS finance_state
                FROM facts GROUP BY warehouse_id%4$s
                """.formatted(product,unit,quantity,products ? ",product_id,base_unit_id" : "");
    }

    private static Criteria movementCriteria(ReportRequest request,List<Long> scope,List<String> grants) {
        var q = new Criteria(request,scope);
        q.coordinates(request);
        q.add(" AND f.movement_type=:type","type",request.movementType()==null ? null : request.movementType().name());
        q.add(" AND f.created_at>=:from","from",request.from());
        q.add(" AND f.created_at<:before","before",request.before());
        if (request.direction()!=null) {
            q.where.append(request.direction()==ReportRequest.Direction.IN ? " AND f.quantity>0" : " AND f.quantity<0");
        }
        q.where.append("""
                 AND ((f.ref_type<>'STOCK_TRANSFER' AND f.movement_type NOT IN ('TRANSFER_OUT','TRANSFER_IN'))
                      OR (:transferRead AND t.source_warehouse_id IN (:scope) AND t.destination_warehouse_id IN (:scope)
                          AND ((f.movement_type='TRANSFER_OUT' AND f.warehouse_id=t.source_warehouse_id)
                            OR (f.movement_type='TRANSFER_IN' AND f.warehouse_id=t.destination_warehouse_id))))
                """);
        q.args.put("transferRead", grants.contains("STOCK_TRANSFER_READ"));
        q.args.put("adjustmentRead", grants.contains("STOCK_ADJUSTMENT_READ"));
        q.args.put("receiptRead", grants.contains("GOODS_RECEIPT_READ"));
        q.args.put("issueRead", grants.contains("GOODS_ISSUE_READ"));
        q.args.put("purchaseRead", grants.contains("PURCHASE_ORDER_READ"));
        q.args.put("salesRead", grants.contains("SALES_ORDER_READ"));
        return q;
    }

    private JdbcClient.StatementSpec page(String body, Criteria q, Key cursor, int limit, boolean descending) {
        String sql = ReportQueryPage.finish(new StringBuilder(body).append(" SELECT * FROM rows"),q.args,cursor,limit,descending);
        return jdbc.sql(sql).params(q.args);
    }

    private static Key key(ResultSet rs) throws SQLException {
        return new Key(rs.getLong("k1"),rs.getLong("k2"),rs.getLong("k3"));
    }

    private static String decimal(ResultSet rs,String column) throws SQLException {
        var value = rs.getBigDecimal(column);
        return value == null ? null : value.toPlainString();
    }

    private static Long lng(ResultSet rs,String column) throws SQLException {
        return rs.getObject(column,Long.class);
    }

    private static final class Criteria {
        private final StringBuilder where = new StringBuilder(" WHERE f.warehouse_id IN (:scope)");
        private final Map<String,Object> args = new LinkedHashMap<>();
        Criteria(ReportRequest request,List<Long> scope) {
            args.put("scope",scope);
            add(" AND f.warehouse_id=:warehouse","warehouse",request.warehouse());
            add(" AND f.product_id=:product","product",request.product());
            add(" AND lower(p.sku)=lower(:sku)","sku",request.sku());
        }
        void coordinates(ReportRequest request) {
            add(" AND f.location_id=:location","location",request.location());
            add(" AND f.batch_id=:batch","batch",request.batch());
        }
        void add(String condition,String key,Object value) {
            if (value != null) {
                where.append(condition);
                args.put(key,value);
            }
        }
    }
}
