package com.nguyentandung.stockflow.wms.reporting.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.OrderReportStore;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ,timeout=10)
public class OrderReports {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Money(String currency, String amount, String evidence) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Row(Long warehouseId, Long supplierId, Long customerId, Long orderId, Long lineId,
                      Long productId, Long baseUnitId, String status, String evidence,
                      long orders, long openOrders, long partialOrders, long completedOrders, long cancelledOrders,
                      BigDecimal ordered, BigDecimal posted, BigDecimal outstanding, BigDecimal reserved,
                      BigDecimal allocationCapacity, Money commercial, Money postingValue) {}

    private final OrderReportStore store;
    private final InventoryReportStore timeout;
    private final PermissionResolver permissions;
    private final WarehouseAccessService access;

    public OrderReports(OrderReportStore store, InventoryReportStore timeout, PermissionResolver permissions,
                        WarehouseAccessService access) {
        this.store=store;
        this.timeout=timeout;
        this.permissions=permissions;
        this.access=access;
    }

    public InventoryReportModels.Page<Row> list(OrderReportRequest request) {
        return list(request, ReportReadMode.PAGE);
    }

    InventoryReportModels.Page<Row> list(OrderReportRequest request, ReportReadMode mode) {
        var grants=permissions.resolveSession(WarehouseAccessService.currentPrincipal())
                .orElseThrow(() -> new AccessDeniedException("Reporting session unavailable"));
        boolean purchasing=request.family()==OrderReportRequest.Family.PURCHASING;
        var effective=grants.permissions();
        require(effective,"REPORT_READ",purchasing?"PURCHASE_ORDER_READ":"SALES_ORDER_READ");
        if(request.warehouse()!=null) require(effective,"WAREHOUSE_READ");
        if(request.partner()!=null || request.group()==OrderReportRequest.Group.SUPPLIER
                || request.group()==OrderReportRequest.Group.CUSTOMER) require(effective,purchasing?"SUPPLIER_READ":"CUSTOMER_READ");
        if(request.product()!=null || request.group()==OrderReportRequest.Group.LINE) require(effective,"PRODUCT_READ");
        if(request.dateBasis()==OrderReportRequest.DateBasis.POSTED_AT) {
            require(effective,purchasing?"GOODS_RECEIPT_READ":"GOODS_ISSUE_READ");
        }
        boolean commercial=request.financial() && effective.contains(purchasing?"PURCHASE_COST_READ":"SALES_PRICE_READ");
        boolean ledger=request.financial() && (purchasing
                ? effective.containsAll(List.of("PURCHASE_COST_READ","GOODS_RECEIPT_READ"))
                : effective.containsAll(List.of("INVENTORY_READ","INVENTORY_COST_READ","GOODS_ISSUE_READ")));
        if(request.financial() && !commercial && !ledger) {
            throw new AccessDeniedException("Reporting financial permission denied");
        }
        var scope=access.currentScope(grants).warehouseIds();
        if(request.warehouse()!=null && !scope.contains(request.warehouse())) {
            throw new AccessDeniedException("Reporting warehouse outside active scope");
        }
        var cursor=request.boundary();
        if(scope.isEmpty()) return new InventoryReportModels.Page<>(Instant.now(),List.of(),null);
        try {
            timeout.limitExecution(mode == ReportReadMode.EXPORT);
            var rows=store.list(request,scope,cursor,commercial,ledger,effective.contains("GOODS_RECEIPT_READ"),mode.rowLimit(request.limit()));
            return mode.finish(rows,request.limit(),request::encode);
        } catch(QueryTimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Reporting query timed out");
        }
    }

    private static void require(List<String> grants,String... required) {
        if(!grants.containsAll(List.of(required))) throw new AccessDeniedException("Reporting permission denied");
    }
}
