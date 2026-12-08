package com.nguyentandung.stockflow.wms.reporting.application;

import static com.nguyentandung.stockflow.wms.reporting.application.InventoryReportModels.*;

import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore.Entry;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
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
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 10)
public class InventoryReports {
    private final InventoryReportStore store;
    private final PermissionResolver permissions;
    private final WarehouseAccessService access;

    public InventoryReports(InventoryReportStore store, PermissionResolver permissions, WarehouseAccessService access) {
        this.store = store;
        this.permissions = permissions;
        this.access = access;
    }

    public Page<Quantity> quantities(ReportRequest request) {
        return quantities(request, ReportReadMode.PAGE);
    }

    Page<Quantity> quantities(ReportRequest request, ReportReadMode mode) {
        var admission = admit(request);
        return execute(request, admission, mode, () -> store.quantities(request, admission.scope, admission.key, mode.rowLimit(request.limit())));
    }

    public Page<Valuation> valuations(ReportRequest request) {
        return valuations(request, ReportReadMode.PAGE);
    }

    Page<Valuation> valuations(ReportRequest request, ReportReadMode mode) {
        var admission = admit(request);
        return execute(request, admission, mode, () -> store.valuations(request, admission.scope, admission.key, mode.rowLimit(request.limit())));
    }

    public Page<Movement> movements(ReportRequest request) {
        return movements(request, ReportReadMode.PAGE);
    }

    Page<Movement> movements(ReportRequest request, ReportReadMode mode) {
        var admission = admit(request);
        return execute(request, admission, mode, () -> store.movements(request, admission.scope, admission.key, admission.grants, mode.rowLimit(request.limit())));
    }

    private record Admission(List<Long> scope, List<String> grants, ReportRequest.Key key) {}

    private Admission admit(ReportRequest r) {
        var current = permissions.resolveSession(WarehouseAccessService.currentPrincipal())
                .orElseThrow(() -> new AccessDeniedException("Reporting session unavailable"));
        var grants = current.permissions();
        require(grants,"REPORT_READ","INVENTORY_READ");
        if (r.kind()==ReportRequest.Kind.VALUATIONS || r.financial()) {
            require(grants,"INVENTORY_COST_READ");
        }
        if (r.warehouse()!=null) require(grants,"WAREHOUSE_READ");
        if (r.product()!=null || r.sku()!=null) require(grants,"PRODUCT_READ");
        if (r.category()!=null) require(grants,"CATEGORY_READ");
        if (r.location()!=null) require(grants,"LOCATION_READ");
        if (r.batch()!=null) require(grants,"BATCH_READ");
        var scope = access.currentScope(current).warehouseIds();
        if (r.warehouse()!=null && !scope.contains(r.warehouse())) {
            throw new AccessDeniedException("Reporting warehouse outside active scope");
        }
        return new Admission(scope,grants,r.boundary());
    }

    private <T> Page<T> execute(ReportRequest request, Admission admission, ReportReadMode mode,
                               java.util.function.Supplier<List<Entry<T>>> query) {
        try {
            store.limitExecution(mode == ReportReadMode.EXPORT);
            if (request.location()!=null && (admission.scope.isEmpty()
                    || !store.locationVisible(request.location(),admission.scope,request.warehouse()))) {
                throw new ResourceNotFoundException("Report location not found");
            }
            if (request.batch()!=null && request.kind()!=ReportRequest.Kind.MOVEMENTS && (admission.scope.isEmpty()
                    || !store.batchVisible(request.batch(),admission.scope,request))) {
                throw new ResourceNotFoundException("Report batch not found");
            }
            List<Entry<T>> found = admission.scope.isEmpty() ? List.of() : query.get();
            return mode.finish(found,request.limit(),request::encode);
        } catch (QueryTimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Reporting query timed out");
        }
    }

    private static void require(List<String> grants,String... required) {
        if (!grants.containsAll(List.of(required))) {
            throw new AccessDeniedException("Reporting permission denied");
        }
    }
}
