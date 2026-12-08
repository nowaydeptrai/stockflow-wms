package com.nguyentandung.stockflow.wms.reporting.infrastructure;

import com.nguyentandung.stockflow.wms.receiving.infrastructure.GoodsReceiptStore;
import com.nguyentandung.stockflow.wms.reporting.application.OrderReportRequest;
import com.nguyentandung.stockflow.wms.reporting.application.DashboardRequest;
import com.nguyentandung.stockflow.wms.reporting.application.OrderReports.Money;
import com.nguyentandung.stockflow.wms.reporting.application.OrderReports.Row;
import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest.Key;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore.Entry;
import com.nguyentandung.stockflow.wms.sales.application.SalesFulfillmentService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrderReportStore {
    private static final String PURCHASE_HISTORY = """
            SELECT h.source,h.quantity,op.posted_at,h.receipt_id AS document_id,
                CASE h.quantity_status WHEN 'VERIFIED' THEN 0 WHEN 'UNRESOLVED_LEGACY' THEN 1
                    WHEN 'MISSING_LINE_EVIDENCE' THEN 2 WHEN 'MISSING_OPERATION_EVIDENCE' THEN 2 ELSE 3 END AS severity,
                CASE WHEN :ledger AND h.financial_status='VERIFIED' THEN h.value_delta END AS amount,
                CASE WHEN :ledger AND h.financial_status='VERIFIED' THEN o.currency END AS currency,
                CASE h.financial_status WHEN 'VERIFIED' THEN 0 WHEN 'MISSING_VALUE_EVIDENCE' THEN 2 ELSE 3 END AS finance
            FROM history h LEFT JOIN goods_receipt_posting_operations op ON op.receipt_id=h.receipt_id
            """;
    private static final String PURCHASE_EVIDENCE_KEYS = """
            SELECT purchase_order_id AS order_id,warehouse_id FROM goods_receipts
            UNION SELECT purchase_order_id,warehouse_id FROM goods_receipt_items
            UNION SELECT ref_id,warehouse_id FROM stock_movements
                WHERE ref_type='PURCHASE_ORDER' AND movement_type='RECEIPT'
            """;
    private static final String SALES_EVIDENCE_KEYS = """
            SELECT sales_order_id AS order_id,warehouse_id FROM goods_issues
            UNION SELECT sales_order_id,warehouse_id FROM goods_issue_items
            UNION SELECT ref_id,warehouse_id FROM stock_movements WHERE ref_type='SALES_ORDER'
            UNION SELECT s.sales_order_id,b.warehouse_id FROM stock_reservations r
                JOIN sales_order_items s ON s.id=r.sales_order_item_id
                JOIN stock_balances b ON b.id=r.stock_balance_id WHERE r.status='FULFILLED'
            """;
    private static final String SALES_RESERVATIONS = """
            reservations AS (
                SELECT o.id AS order_id,s.id AS source,
                    sum(r.quantity) FILTER (WHERE r.product_id=s.product_id AND r.expires_at IS NULL
                        AND b.product_id=s.product_id AND made.operation_id IS NOT NULL
                        AND ended.operation_id IS NULL) AS reserved,
                    bool_or(r.product_id<>s.product_id OR r.expires_at IS NOT NULL OR b.product_id<>s.product_id
                        OR made.operation_id IS NULL OR ended.operation_id IS NOT NULL) AS invalid
                FROM cohort o JOIN sales_order_items s ON s.sales_order_id=o.id
                JOIN stock_reservations r ON r.sales_order_item_id=s.id AND r.status='ACTIVE'
                JOIN stock_balances b ON b.id=r.stock_balance_id AND b.warehouse_id=o.warehouse_id
                LEFT JOIN stock_reservation_operations made ON made.reservation_id=r.id AND made.action='CREATE'
                LEFT JOIN stock_reservation_operations ended ON ended.reservation_id=r.id AND ended.action IN ('RELEASE','CONSUME')
                GROUP BY o.id,s.id
            ),
            """;
    private static final String STATUS = """
            CASE severity WHEN 3 THEN 'DISCREPANCY' WHEN 2 THEN 'MISSING'
                          WHEN 1 THEN 'UNSUPPORTED' ELSE 'VERIFIED' END
            """;

    private final JdbcClient jdbc;

    public OrderReportStore(JdbcClient jdbc) { this.jdbc=jdbc; }

    public List<Entry<Row>> list(OrderReportRequest request,List<Long> scope,Key cursor,
                                 boolean commercial,boolean ledger,boolean receiptVisible,int limit) {
        boolean purchase = request.family()==OrderReportRequest.Family.PURCHASING;
        var args = new LinkedHashMap<String,Object>();
        boolean pageHeaders = request.group()==OrderReportRequest.Group.ORDER
                && request.dateBasis()==OrderReportRequest.DateBasis.CREATED_AT;
        var sql = orderFacts(request,scope,commercial,ledger,args,pageHeaders ? limit : null,cursor);
        sql.append(", rows AS (");
        sql.append(project(request)).append(") SELECT rows.*, ").append(STATUS).append(" AS evidence FROM rows");
        return jdbc.sql(ReportQueryPage.finish(sql,args,cursor,limit,false)).params(args).query((rs,n)-> {
            Money commercialValue=commercial?money(rs,"commercial_amount","commercial_currency","commercial_state"):null;
            Money postingValue=ledger?money(rs,"posting_value","posting_currency","posting_state"):null;
            String evidence=rs.getString("evidence");
            if(purchase && !receiptVisible && !"VERIFIED".equals(evidence)) evidence="MISSING";
            var result=new Row(lng(rs,"warehouse_id"),purchase?lng(rs,"partner_id"):null,purchase?null:lng(rs,"partner_id"),
                    lng(rs,"order_id"),lng(rs,"line_id"),lng(rs,"product_id"),lng(rs,"base_unit_id"),rs.getString("status"),
                    evidence,rs.getLong("orders"),rs.getLong("open_orders"),rs.getLong("partial_orders"),rs.getLong("completed_orders"),
                    rs.getLong("cancelled_orders"),rs.getBigDecimal("ordered"),rs.getBigDecimal("posted"),
                    rs.getBigDecimal("outstanding"),rs.getBigDecimal("reserved"),rs.getBigDecimal("allocation_capacity"),
                    commercialValue,postingValue);
            return new Entry<>(new Key(rs.getLong("k1"),rs.getLong("k2"),rs.getLong("k3")),result);
        }).list();
    }

    private static StringBuilder orderFacts(OrderReportRequest request,List<Long> scope,
                                            boolean commercial,boolean ledger,Map<String,Object> args,Integer headerLimit,Key cursor) {
        boolean purchase=request.family()==OrderReportRequest.Family.PURCHASING;
        String headers=purchase?"purchase_orders":"sales_orders";
        String items=purchase?"purchase_order_items":"sales_order_items";
        String link=purchase?"purchase_order_id":"sales_order_id";
        String partner=purchase?"supplier_id":"customer_id";
        args.put("scope",scope);
        args.put("commercial",commercial);
        args.put("ledger",ledger);

        var sql=new StringBuilder("""
                WITH candidates AS MATERIALIZED (
                    SELECT o.*,o.%s AS partner_id FROM %s o WHERE o.warehouse_id IN (:scope)
                """.formatted(partner,headers));
        and(sql,args,"o.warehouse_id=:warehouse","warehouse",request.warehouse());
        and(sql,args,"o."+partner+"=:partner","partner",request.partner());
        and(sql,args,"o.status=:status","status",request.status()==null?null:request.status().name());
        and(sql,args,"EXISTS (SELECT 1 FROM "+items+" s WHERE s."+link+"=o.id AND s.product_id=:product)",
                "product",request.product());
        if(request.dateBasis()==OrderReportRequest.DateBasis.CREATED_AT) {
            and(sql,args,"o.created_at>=:from","from",request.start());
            and(sql,args,"o.created_at<:to","to",request.end());
        }
        if (headerLimit != null) {
            if (cursor != null) {
                sql.append(" AND (o.warehouse_id,o.id,0::bigint)>(:k1,:k2,:k3)");
                args.put("k1",cursor.first());
                args.put("k2",cursor.second());
                args.put("k3",cursor.third());
            }
            sql.append(" ORDER BY o.warehouse_id,o.id LIMIT :limit");
        }
        sql.append("), evidence_keys AS (")
                .append(purchase ? PURCHASE_EVIDENCE_KEYS : SALES_EVIDENCE_KEYS)
                .append("), evidence_orders AS MATERIALIZED (SELECT o.* FROM candidates o "
                        + "JOIN evidence_keys k ON (k.order_id,k.warehouse_id)=(o.id,o.warehouse_id)) "
                        + ", history AS MATERIALIZED (SELECT o.id AS order_id,h.* FROM evidence_orders o CROSS JOIN LATERAL (")
                .append(purchase ? GoodsReceiptStore.reportingHistory()+PURCHASE_HISTORY : salesHistory())
                .append(") h), cohort AS (SELECT o.* FROM candidates o WHERE true");
        if(request.dateBasis()==OrderReportRequest.DateBasis.POSTED_AT) {
            and(sql,args,"EXISTS (SELECT 1 FROM history h WHERE h.order_id=o.id AND h.severity=0 "
                    +"AND h.posted_at>=:from AND h.posted_at<:to)","from",request.start());
            args.put("to",request.end());
        }
        sql.append("), ").append(purchase ? """
                reservations AS (
                    SELECT NULL::bigint AS order_id,NULL::bigint AS source,NULL::numeric AS reserved,false AS invalid WHERE false
                ),
                """ : SALES_RESERVATIONS);
        sql.append("""
                history_by_line AS (
                    SELECT order_id,source,sum(quantity) FILTER (WHERE severity=0) AS posted,
                        max(posted_at) FILTER (WHERE severity=0) AS last_posted,
                        max(severity) AS severity,max(finance) AS finance,sum(amount) AS posting_value,
                        min(currency) AS posting_currency,count(DISTINCT currency) AS currencies
                    FROM history GROUP BY order_id,source
                ), orphan AS (
                    SELECT h.order_id,max(greatest(h.severity,CASE WHEN h.source IS NULL THEN h.severity ELSE 3 END)) AS severity
                    FROM history_by_line h LEFT JOIN %1$s l ON l.id=h.source AND l.%2$s=h.order_id
                    WHERE l.id IS NULL GROUP BY h.order_id
                ), terms AS (
                    SELECT o.id AS order_id,o.warehouse_id,o.partner_id,o.status,o.currency,l.id AS line_id,
                        l.product_id,l.base_unit_id,CASE WHEN l.base_unit_id IS NOT NULL THEN l.%3$s END AS ordered,coalesce(h.posted,0) AS posted,h.last_posted,
                        CASE WHEN %4$s AND l.base_unit_id IS NOT NULL AND NOT coalesce(r.invalid,false) THEN coalesce(r.reserved,0) END AS reserved,
                        greatest(coalesce(h.severity,0),coalesce(orphan.severity,0),
                            CASE WHEN l.base_unit_id IS NULL THEN 1 ELSE 0 END,
                            CASE WHEN coalesce(h.posted,0)>l.%3$s OR coalesce(r.invalid,false)
                                OR coalesce(h.posted,0)+coalesce(r.reserved,0)>l.%3$s THEN 3 ELSE 0 END) AS severity,
                        CASE WHEN :commercial AND l.order_unit_id IS NOT NULL AND
                            (o.status NOT IN ('DRAFT','CANCELLED') OR (o.status='CANCELLED' AND EXISTS (
                                SELECT 1 FROM audit_logs a WHERE a.entity_type='%5$s' AND a.entity_id=o.id::text
                                AND a.action='%5$s_SUBMITTED'))) THEN l.%6$s*l.%7$s END AS commercial_amount,
                        coalesce(h.posting_value,0) AS posting_value,coalesce(h.posting_currency,o.currency) AS posting_currency,
                        greatest(coalesce(h.finance,0),CASE WHEN h.currencies>1 THEN 3 ELSE 0 END) AS finance
                    FROM cohort o JOIN %1$s l ON l.%2$s=o.id
                    LEFT JOIN history_by_line h ON h.order_id=o.id AND h.source=l.id
                    LEFT JOIN reservations r ON r.order_id=o.id AND r.source=l.id
                    LEFT JOIN orphan ON orphan.order_id=o.id
                ), per_order AS (
                    SELECT o.id AS order_id,o.warehouse_id,o.partner_id,o.status,o.currency,
                        greatest(coalesce(max(t.severity),0),coalesce(max(orphan.severity),0),
                            CASE WHEN coalesce(bool_or(t.posted>0),false) AND o.status NOT IN ('CONFIRMED','COMPLETED') THEN 3
                                 WHEN count(t.line_id)=0 AND o.status IN ('CONFIRMED','COMPLETED') THEN 2
                                 WHEN coalesce(max(t.severity),0)=0 AND count(t.line_id)>0 AND
                                     (o.status='COMPLETED')<>bool_and(t.posted=t.ordered) THEN 3 ELSE 0 END) AS severity,
                        coalesce(bool_or(t.posted>0),false) AS any_posted,
                        max(t.last_posted) AS last_posted,
                        coalesce(bool_or(t.ordered>t.posted+t.reserved),false) AS awaiting_allocation,
                        coalesce(bool_or(t.reserved>0),false) AS awaiting_issue,
                        sum(t.commercial_amount) AS commercial_amount,
                        CASE WHEN o.status IN ('DRAFT','CANCELLED') AND count(t.commercial_amount)=0 THEN -1
                             WHEN count(t.commercial_amount)<>count(t.line_id) OR count(t.line_id)=0 THEN 2 ELSE 0 END AS commercial_state,
                        coalesce(sum(t.posting_value),0) AS posting_value,coalesce(min(t.posting_currency),o.currency) AS posting_currency,
                        greatest(coalesce(max(t.finance),0),CASE WHEN count(DISTINCT t.posting_currency)>1 THEN 3 ELSE 0 END) AS finance
                    FROM cohort o LEFT JOIN terms t ON t.order_id=o.id LEFT JOIN orphan ON orphan.order_id=o.id
                    GROUP BY o.id,o.warehouse_id,o.partner_id,o.status,o.currency
                )
                """.formatted(items,link,purchase?"base_quantity":"quantity",purchase?"false":"true",
                purchase?"PURCHASE_ORDER":"SALES_ORDER",purchase?"quantity":"entered_quantity",purchase?"unit_cost":"unit_price"));
        return sql;
    }

    public record OrderTotals(long open, long pending, long completed, long cancelled, long partial,
                              long allocation, long issue, long completedInPeriod, long unclassifiedCompletions,
                              long candidates, long verified, int severity, int completionSeverity) {}
    public record OrderTrend(java.time.LocalDate bucket, long created, long completed, long postings) {}

    public OrderTotals dashboardOrders(OrderReportRequest request, List<Long> scope, DashboardRequest dashboard,
                                       boolean sourceRead) {
        var args = new LinkedHashMap<String,Object>();
        var sql = orderFacts(request,scope,false,false,args,null,null);
        args.put("completionEvidence",sourceRead && dashboard.from()!=null);
        args.put("windowStart",dashboard.from()==null ? null : dashboard.start());
        args.put("windowEnd",dashboard.to()==null ? null : dashboard.end());
        sql.append("""
                SELECT count(*) FILTER (WHERE status IN ('DRAFT','PENDING_APPROVAL','CONFIRMED')) AS open,
                    count(*) FILTER (WHERE status='PENDING_APPROVAL') AS pending,
                    count(*) FILTER (WHERE status='COMPLETED') AS completed,
                    count(*) FILTER (WHERE status='CANCELLED') AS cancelled,
                    count(*) FILTER (WHERE status='CONFIRMED' AND severity=0 AND any_posted) AS partial,
                    count(*) FILTER (WHERE status='CONFIRMED' AND severity=0 AND awaiting_allocation) AS allocation,
                    count(*) FILTER (WHERE status='CONFIRMED' AND severity=0 AND awaiting_issue) AS issue,
                    count(*) FILTER (WHERE :completionEvidence AND status='COMPLETED' AND severity=0
                        AND last_posted>=cast(:windowStart AS timestamptz) AND last_posted<cast(:windowEnd AS timestamptz)) AS completed_in_period,
                    count(*) FILTER (WHERE status='COMPLETED' AND (severity<>0 OR last_posted IS NULL)) AS unclassified_completions,
                    count(*) FILTER (WHERE status IN ('CONFIRMED','COMPLETED')) AS candidates,
                    count(*) FILTER (WHERE status IN ('CONFIRMED','COMPLETED') AND severity=0) AS verified,
                    coalesce(max(severity) FILTER (WHERE status='CONFIRMED'),0) AS severity,
                    coalesce(max(CASE WHEN severity=0 AND last_posted IS NULL THEN 2 ELSE severity END)
                        FILTER (WHERE status='COMPLETED'),0) AS completion_severity
                FROM per_order
                """);
        return jdbc.sql(sql.toString()).params(args).query(OrderTotals.class).single();
    }

    public List<OrderTrend> dashboardTrends(OrderReportRequest request, List<Long> scope, DashboardRequest dashboard,
                                            boolean sourceRead) {
        var args = new LinkedHashMap<String,Object>();
        StringBuilder sql;
        String table = request.family()==OrderReportRequest.Family.PURCHASING ? "purchase_orders" : "sales_orders";
        if (sourceRead) {
            sql = orderFacts(request,scope,false,false,args,null,null);
            sql.append("""
                    , buckets AS (
                        SELECT created_at AS at,1 AS created,0 AS completed,0 AS postings FROM cohort
                        UNION ALL
                        SELECT last_posted,0,1,0 FROM per_order WHERE status='COMPLETED' AND severity=0
                        UNION ALL
                        SELECT max(posted_at),0,0,1 FROM history WHERE document_id IS NOT NULL
                        GROUP BY document_id HAVING max(severity)=0
                    )
                    """);
        } else {
            sql = new StringBuilder("WITH buckets AS (SELECT created_at AS at,1 AS created,0 AS completed,0 AS postings FROM ")
                    .append(table).append(" WHERE warehouse_id IN (:scope)) ");
            args.put("scope",scope);
        }
        args.put("from",dashboard.start());
        args.put("to",dashboard.end());
        args.put("bucket",dashboard.bucketUnit());
        sql.append("""
                SELECT date_trunc(:bucket, at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS bucket_start,
                    sum(created) AS created,sum(completed) AS completed,sum(postings) AS postings
                FROM buckets WHERE at>=:from AND at<:to GROUP BY bucket_start ORDER BY bucket_start
                """);
        return jdbc.sql(sql.toString()).params(args).query((rs,n) -> new OrderTrend(
                rs.getObject("bucket_start",java.time.LocalDate.class),rs.getLong("created"),rs.getLong("completed"),
                rs.getLong("postings"))).list();
    }


    private static String salesHistory() {
        return """
                SELECT h.source,h.quantity,h.posted_at,h.document_id,
                    CASE WHEN h.verified AND l.product_id=h.product_id AND l.base_unit_id=h.base_unit_id THEN 0
                         WHEN NOT h.trusted_claims THEN 1 WHEN l.id IS NOT NULL AND h.missing THEN 2 ELSE 3 END AS severity,
                    CASE WHEN :ledger AND h.value_delta<=0 THEN -h.value_delta END AS amount,
                    CASE WHEN :ledger THEN h.currency END AS currency,
                    CASE WHEN h.value_delta IS NULL OR h.currency IS NULL THEN 2
                         WHEN h.value_delta>0 THEN 3 ELSE 0 END AS finance
                FROM (
                """+SalesFulfillmentService.reportingIssues()+"""
                ) h LEFT JOIN sales_order_items l ON l.id=h.source AND l.sales_order_id=o.id
                UNION ALL
                SELECT NULL,NULL,NULL,NULL,1,NULL,NULL,2
                WHERE EXISTS (SELECT 1 FROM stock_movements m WHERE m.ref_type='SALES_ORDER' AND m.ref_id=o.id
                                AND m.warehouse_id=o.warehouse_id)
                    OR EXISTS (SELECT 1 FROM goods_issues g WHERE g.sales_order_id=o.id AND g.warehouse_id=o.warehouse_id
                        AND g.status='COMPLETED' AND NOT g.trusted_claims
                        AND NOT EXISTS (SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id))
                UNION ALL
                SELECT s.id,NULL,NULL,NULL,2,NULL,NULL,2
                FROM sales_order_items s
                WHERE s.sales_order_id=o.id AND EXISTS (
                    SELECT 1 FROM stock_reservations r JOIN stock_balances b ON b.id=r.stock_balance_id
                    WHERE r.sales_order_item_id=s.id AND r.status='FULFILLED' AND b.warehouse_id=o.warehouse_id
                      AND NOT EXISTS (SELECT 1 FROM goods_issue_items i
                          JOIN goods_issue_posting_operations p ON p.issue_id=i.goods_issue_id
                          WHERE i.reservation_id=r.id AND i.sales_order_item_id=s.id))
                """;
    }

    private static String project(OrderReportRequest request) {
        if(request.group()==OrderReportRequest.Group.LINE) {
            return """
                    SELECT t.warehouse_id AS k1,t.order_id AS k2,t.line_id AS k3,t.warehouse_id,NULL::bigint AS partner_id,
                        t.order_id,t.line_id,t.product_id,t.base_unit_id,t.status,
                        greatest(t.severity,p.severity) AS severity,0 AS orders,0 AS open_orders,0 AS partial_orders,
                        0 AS completed_orders,0 AS cancelled_orders,t.ordered,
                        CASE WHEN p.severity=0 THEN t.posted END AS posted,
                        CASE WHEN p.severity=0 AND t.status IN ('CONFIRMED','COMPLETED') THEN t.ordered-t.posted END AS outstanding,
                        t.reserved,CASE WHEN p.severity=0 AND t.status IN ('CONFIRMED','COMPLETED')
                            THEN t.ordered-t.posted-t.reserved END AS allocation_capacity,
                        t.commercial_amount,t.currency AS commercial_currency,
                        CASE WHEN t.status IN ('DRAFT','CANCELLED') AND t.commercial_amount IS NULL THEN -1
                             WHEN t.commercial_amount IS NULL THEN 2 ELSE 0 END AS commercial_state,
                        t.posting_value,t.posting_currency,greatest(p.severity,t.finance) AS posting_state
                    FROM terms t JOIN per_order p USING (order_id)
                    """;
        }
        boolean order=request.group()==OrderReportRequest.Group.ORDER;
        boolean partner=request.group()==OrderReportRequest.Group.SUPPLIER || request.group()==OrderReportRequest.Group.CUSTOMER;
        return """
                SELECT warehouse_id AS k1,%1$s AS k2,0::bigint AS k3,warehouse_id,
                    %2$s AS partner_id,%3$s AS order_id,NULL::bigint AS line_id,NULL::bigint AS product_id,
                    NULL::bigint AS base_unit_id,%4$s AS status,max(severity) AS severity,count(*) AS orders,
                    count(*) FILTER (WHERE status IN ('DRAFT','PENDING_APPROVAL','CONFIRMED')) AS open_orders,
                    count(*) FILTER (WHERE severity=0 AND status='CONFIRMED' AND any_posted) AS partial_orders,
                    count(*) FILTER (WHERE status='COMPLETED') AS completed_orders,
                    count(*) FILTER (WHERE status='CANCELLED') AS cancelled_orders,
                    NULL::numeric AS ordered,NULL::numeric AS posted,NULL::numeric AS outstanding,
                    NULL::numeric AS reserved,NULL::numeric AS allocation_capacity,
                    sum(commercial_amount) AS commercial_amount,min(currency) FILTER (WHERE commercial_state=0) AS commercial_currency,
                    greatest(max(commercial_state),CASE WHEN count(DISTINCT currency) FILTER (WHERE commercial_state=0)>1
                        THEN 3 ELSE -1 END) AS commercial_state,
                    sum(posting_value) AS posting_value,min(posting_currency) AS posting_currency,
                    greatest(max(severity),max(finance),CASE WHEN count(DISTINCT posting_currency)>1 THEN 3 ELSE 0 END) AS posting_state
                FROM per_order GROUP BY warehouse_id%5$s
                """.formatted(order?"order_id":partner?"partner_id":"0::bigint",partner?"partner_id":"NULL::bigint",
                order?"order_id":"NULL::bigint",order?"status":"NULL::text",order?",order_id,status":partner?",partner_id":"");
    }

    private static Money money(ResultSet rs,String amount,String currency,String state) throws SQLException {
        int severity=rs.getInt(state);
        var decimal=rs.getBigDecimal(amount);
        String label=switch(severity) {
            case -1 -> "NOT_APPLICABLE";
            case 1 -> "UNSUPPORTED";
            case 2 -> "MISSING";
            case 3 -> "DISCREPANCY";
            default -> "VERIFIED";
        };
        return new Money(severity==0?rs.getString(currency):null,severity==0 && decimal!=null?decimal.toPlainString():null,label);
    }

    private static Long lng(ResultSet rs,String name) throws SQLException { return rs.getObject(name,Long.class); }

    private static void and(StringBuilder sql,Map<String,Object> args,String condition,String name,Object value) {
        if(value!=null) { sql.append(" AND ").append(condition); args.put(name,value); }
    }
}
