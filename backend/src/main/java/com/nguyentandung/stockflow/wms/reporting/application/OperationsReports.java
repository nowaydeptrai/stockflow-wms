package com.nguyentandung.stockflow.wms.reporting.application;

import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.reporting.application.InventoryReportModels.Page;
import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportModels.*;
import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportRequest.Group;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore.Entry;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.OperationsReportStore;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Function;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 10)
public class OperationsReports {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final OperationsReportStore store;
    private final InventoryReportStore inventory;
    private final PermissionResolver permissions;
    private final WarehouseAccessService access;

    public OperationsReports(OperationsReportStore store, InventoryReportStore inventory,
                             PermissionResolver permissions, WarehouseAccessService access) {
        this.store = store;
        this.inventory = inventory;
        this.permissions = permissions;
        this.access = access;
    }

    public Page<Warehouse> warehouses(OperationsReportRequest request) {
        return warehouses(request, ReportReadMode.PAGE);
    }

    Page<Warehouse> warehouses(OperationsReportRequest request, ReportReadMode mode) {
        var admission = admit(request);
        require(admission.grants(), "WAREHOUSE_READ", "INVENTORY_READ");
        if (request.product() != null || request.group() == Group.PRODUCT) require(admission.grants(), "PRODUCT_READ");
        boolean locations = request.group() == Group.WAREHOUSE && admission.grants().contains("LOCATION_READ");
        return page(request, admission, mode, null, locations, key -> store.warehouses(request, admission.scope(), key, locations, mode.rowLimit(request.limit())));
    }

    public Page<Batch> batches(OperationsReportRequest request) {
        return batches(request, ReportReadMode.PAGE);
    }

    Page<Batch> batches(OperationsReportRequest request, ReportReadMode mode) {
        var admission = admit(request);
        require(admission.grants(), "BATCH_READ", "INVENTORY_READ");
        if (request.product() != null) require(admission.grants(), "PRODUCT_READ");
        LocalDate date = LocalDate.now(BUSINESS_ZONE);
        return page(request, admission, mode, date, false, key -> store.batches(request, admission.scope(), key, date, mode.rowLimit(request.limit())));
    }

    public Page<Count> stocktaking(OperationsReportRequest request) {
        return stocktaking(request, ReportReadMode.PAGE);
    }

    Page<Count> stocktaking(OperationsReportRequest request, ReportReadMode mode) {
        var admission = admit(request);
        require(admission.grants(), "STOCKTAKING_READ");
        if (request.variance() || request.corrections()) require(admission.grants(), "STOCKTAKING_REVIEW");
        if (request.corrections()) require(admission.grants(), "STOCK_ADJUSTMENT_READ");
        return page(request, admission, mode, null, false, key -> store.counts(request, admission.scope(), key, mode.rowLimit(request.limit())));
    }

    private record Admission(List<String> grants, List<Long> scope) {}

    private Admission admit(OperationsReportRequest request) {
        var current = permissions.resolveSession(WarehouseAccessService.currentPrincipal())
                .orElseThrow(() -> new AccessDeniedException("Reporting session unavailable"));
        var grants = current.permissions();
        require(grants, "REPORT_READ");
        var scope = access.currentScope(current).warehouseIds();
        if (request.warehouse() != null) {
            require(grants, "WAREHOUSE_READ");
            if (!scope.contains(request.warehouse())) throw new AccessDeniedException("Reporting warehouse outside active scope");
            scope = List.of(request.warehouse());
        }
        return new Admission(grants, scope);
    }

    private <T> Page<T> page(OperationsReportRequest request, Admission admission, ReportReadMode mode, LocalDate date, boolean locations,
                             Function<ReportRequest.Key, List<Entry<T>>> query) {
        var key = request.boundary(date, locations);
        if (admission.scope().isEmpty()) return new Page<>(Instant.now(), List.of(), null);
        try {
            inventory.limitExecution(mode == ReportReadMode.EXPORT);
            var rows = query.apply(key);
            return mode.finish(rows,request.limit(),boundary -> request.encode(boundary,date,locations));
        } catch (QueryTimeoutException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Reporting query timed out");
        }
    }

    private static void require(List<String> grants, String... required) {
        if (!grants.containsAll(List.of(required))) throw new AccessDeniedException("Reporting permission denied");
    }
}
