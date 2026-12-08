package com.nguyentandung.stockflow.wms.reporting.application;

import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.reporting.application.DashboardModels.*;
import com.nguyentandung.stockflow.wms.reporting.application.OrderReportRequest.Family;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore.MovementTrend;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.OperationsReportStore;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.OrderReportStore;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.OrderReportStore.OrderTrend;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 10)
public class DashboardReports {
    private final InventoryReportStore inventory;
    private final OrderReportStore orders;
    private final OperationsReportStore operations;
    private final PermissionResolver permissions;
    private final WarehouseAccessService access;

    public DashboardReports(InventoryReportStore inventory, OrderReportStore orders, OperationsReportStore operations,
                            PermissionResolver permissions, WarehouseAccessService access) {
        this.inventory = inventory;
        this.orders = orders;
        this.operations = operations;
        this.permissions = permissions;
        this.access = access;
    }

    public Dashboard read(DashboardRequest request) {
        var current = permissions.resolveSession(WarehouseAccessService.currentPrincipal())
                .filter(g -> g.permissions().contains("REPORT_READ"))
                .orElseThrow(() -> new AccessDeniedException("Dashboard permission denied"));
        List<Long> scope = access.currentScope(current).warehouseIds();
        Long warehouse = request.warehouse();
        if (warehouse != null && (!current.permissions().contains("WAREHOUSE_READ") || !scope.contains(warehouse))) {
            throw new AccessDeniedException("Dashboard warehouse outside active scope");
        }
        var read = new Access(current.permissions(), scope, warehouse == null ? scope : List.of(warehouse));
        try {
            inventory.limitExecution();
            return new Dashboard(Instant.now(), inventory(request,read), expiry(request,read),
                    orderSummary(request,read,Family.PURCHASING), orderSummary(request,read,Family.SALES),
                    operations(request,read), trends(request,read));
        } catch (QueryTimeoutException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Dashboard query timed out");
        }
    }

    private Inventory inventory(DashboardRequest request, Access read) {
        if (!read.can("INVENTORY_READ")) return null;
        var total = inventory.dashboardQuantities(read.selectedSql());
        Metric<Money> value = null;
        if (request.financial() && read.can("INVENTORY_COST_READ")) {
            var valuation = inventory.dashboardValuation(read.selectedSql());
            if (valuation.mismatch()>0) value = Metric.unavailable(Evidence.DISCREPANCY);
            else if (valuation.missing()>0) value = Metric.unavailable(Evidence.UNAVAILABLE);
            else value = Metric.known(new Money(valuation.amount(),"VND"));
        }
        return new Inventory(read.can("WAREHOUSE_READ") ? (long)read.selected().size() : null,
                total.stocked(),total.available(),total.zeroAvailable(),value);
    }

    private Expiry expiry(DashboardRequest request, Access read) {
        if (request.horizon()==null || !read.can("INVENTORY_READ","BATCH_READ")) return null;
        var today = LocalDate.now(DashboardRequest.BUSINESS_ZONE);
        var total = operations.dashboardExpiry(read.selectedSql(),today,request.horizon());
        return new Expiry(today,request.horizon(),total.expired(),total.expiring(),total.outsideHorizon(),total.undated());
    }

    private Orders orderSummary(DashboardRequest request, Access read, Family family) {
        boolean purchase = family == Family.PURCHASING;
        if (!read.can(domain(family))) return null;
        boolean posting = read.can(source(family));
        var count = orders.dashboardOrders(orderRequest(family),read.selectedSql(),request,posting);
        var coverage = count.candidates()==0 ? Metric.<String>unavailable(Evidence.UNDEFINED)
                : Metric.known(BigDecimal.valueOf(count.verified()).divide(BigDecimal.valueOf(count.candidates()),4,
                RoundingMode.HALF_UP).toPlainString());
        Evidence openEvidence = evidence(count.severity(),purchase && !posting);
        var partial = new Metric<>(count.partial(), openEvidence);
        Metric<Long> completed = null;
        if (posting && request.from()!=null) {
            completed = count.unclassifiedCompletions()==0 ? Metric.known(count.completedInPeriod())
                    : Metric.unavailable(evidence(count.completionSeverity(),false));
        }
        return new Orders(count.open(),count.pending(),count.completed(),count.cancelled(),partial,
                purchase ? null : new Metric<>(count.allocation(),openEvidence),
                purchase ? null : new Metric<>(count.issue(),openEvidence),completed,coverage);
    }

    private Operations operations(DashboardRequest request, Access read) {
        Queue transfer = read.can("STOCK_TRANSFER_READ")
                ? operations.dashboardQueue(read.selectedSql(),read.scopeSql(),true) : null;
        Queue adjustment = read.can("STOCK_ADJUSTMENT_READ")
                ? operations.dashboardQueue(read.selectedSql(),read.scopeSql(),false) : null;
        Stocktaking stocktaking = null;
        Corrections corrections = null;
        if (read.can("STOCKTAKING_READ")) {
            boolean correctionRead = request.corrections() && read.can("STOCKTAKING_REVIEW","STOCK_ADJUSTMENT_READ");
            var count = operations.dashboardStocktaking(read.selectedSql(),correctionRead);
            stocktaking = new Stocktaking(count.openSessions(),count.coordinates(),count.observed(),count.countedZero(),count.uncounted());
            if (correctionRead) {
                corrections = new Corrections(count.pending(),count.unverified()>0
                        ? Metric.unavailable(Evidence.UNAVAILABLE) : Metric.known(count.outstanding()));
            }
        }
        return transfer==null && adjustment==null && stocktaking==null ? null
                : new Operations(transfer,adjustment,stocktaking,corrections);
    }

    private Trends trends(DashboardRequest request, Access read) {
        if (request.from()==null || !read.canAny("INVENTORY_READ","PURCHASE_ORDER_READ","SALES_ORDER_READ")) return null;
        boolean movement = read.can("INVENTORY_READ");
        boolean finance = request.financial() && movement && read.can("INVENTORY_COST_READ");
        Map<LocalDate,List<MovementTrend>> movements = movement ? inventory.dashboardMovements(
                new ReportRequest(ReportRequest.Kind.MOVEMENTS,ReportRequest.Group.WAREHOUSE,
                        request.warehouse(),null,null,null,null,null,null,null,null,
                        request.start(),request.end(),finance,1,null),
                read.scopeSql(),read.grants(),request.bucketUnit()).stream()
                .collect(Collectors.groupingBy(MovementTrend::bucket)) : Map.of();
        var purchase = orderTrends(request,read,Family.PURCHASING);
        var sales = orderTrends(request,read,Family.SALES);
        var buckets = request.bucketStarts().stream().map(bucket -> {
            var moves = movements.getOrDefault(bucket,List.of());
            LocalDate end = request.next(bucket);
            var p = purchase.getOrDefault(bucket,new OrderTrend(bucket,0,0,0));
            var s = sales.getOrDefault(bucket,new OrderTrend(bucket,0,0,0));
            boolean po = read.can(domain(Family.PURCHASING));
            boolean so = read.can(domain(Family.SALES));
            boolean receipt = po && read.can(source(Family.PURCHASING));
            boolean issue = so && read.can(source(Family.SALES));
            return new TrendBucket(bucket.isBefore(request.from()) ? request.from() : bucket,
                    end.isAfter(request.to()) ? request.to() : end,
                    movement ? movementCounts(moves) : null,po ? p.created() : null,so ? s.created() : null,
                    receipt ? p.completed() : null,issue ? s.completed() : null,receipt ? p.postings() : null,
                    issue ? s.postings() : null,finance ? movementValue(moves) : null);
        }).toList();
        return new Trends(request.from(),request.to(),request.bucket(),buckets);
    }

    private Map<LocalDate,OrderTrend> orderTrends(DashboardRequest request,Access read,Family family) {
        if (!read.can(domain(family))) return Map.of();
        return orders.dashboardTrends(orderRequest(family),read.selectedSql(),request,read.can(source(family))).stream()
                .collect(Collectors.toMap(OrderTrend::bucket,Function.identity()));
    }

    private static Map<String,Long> movementCounts(List<MovementTrend> moves) {
        var counts = new LinkedHashMap<String,Long>();
        for (var move : moves) counts.put(move.type(),move.movements());
        return counts;
    }

    private static Metric<Money> movementValue(List<MovementTrend> moves) {
        if (moves.stream().anyMatch(m -> m.valued()!=m.movements())) return null;
        int severity = moves.stream().mapToInt(MovementTrend::severity).max().orElse(0);
        if (severity!=0) return Metric.unavailable(severity==2 ? Evidence.DISCREPANCY : Evidence.UNSUPPORTED);
        BigDecimal amount = moves.stream().map(MovementTrend::value).reduce(BigDecimal.ZERO,BigDecimal::add);
        return Metric.known(new Money(amount.toPlainString(),"VND"));
    }

    private static Evidence evidence(int severity,boolean restricted) {
        if (severity==0) return Evidence.VERIFIED;
        if (restricted || severity==2) return Evidence.UNAVAILABLE;
        return severity==3 ? Evidence.DISCREPANCY : Evidence.UNSUPPORTED;
    }

    private static OrderReportRequest orderRequest(Family family) {
        return new OrderReportRequest(family,OrderReportRequest.Group.ORDER,null,null,null,null,
                OrderReportRequest.DateBasis.CREATED_AT,null,null,false,1,null);
    }

    private static String domain(Family family) {
        return family==Family.PURCHASING ? "PURCHASE_ORDER_READ" : "SALES_ORDER_READ";
    }

    private static String source(Family family) {
        return family==Family.PURCHASING ? "GOODS_RECEIPT_READ" : "GOODS_ISSUE_READ";
    }

    private record Access(List<String> grants,List<Long> scope,List<Long> selected) {
        boolean can(String... required) { return grants.containsAll(List.of(required)); }
        boolean canAny(String... options) { return List.of(options).stream().anyMatch(grants::contains); }
        List<Long> scopeSql() { return scope.isEmpty() ? Collections.singletonList(null) : scope; }
        List<Long> selectedSql() { return selected.isEmpty() ? Collections.singletonList(null) : selected; }
    }
}
