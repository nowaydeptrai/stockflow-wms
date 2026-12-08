package com.nguyentandung.stockflow.wms.system.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import com.nguyentandung.stockflow.wms.system.infrastructure.OperationalAuditStore;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperationalAuditQuery {
    public enum Family {
        STOCKTAKING_SESSION("STOCKTAKING_READ", "stocktaking_sessions", "warehouse_id", null, "STOCKTAKING",
                "CREATED", "SCOPE_EXTENDED", "WINDOW_OPENED", "OBSERVED", "REVIEWED", "RECOUNT_REQUESTED",
                "CORRECTION_CREATED", "CORRECTION_REPLACED", "COMPLETED", "CANCELLED"),
        STOCK_ADJUSTMENT("STOCK_ADJUSTMENT_READ", "stock_adjustments", "warehouse_id", null, "STOCK_ADJUSTMENT",
                "CREATED", "UPDATED", "SUBMITTED", "APPROVED", "CANCELLED", "POSTED"),
        STOCK_TRANSFER("STOCK_TRANSFER_READ", "stock_transfers", "source_warehouse_id", "destination_warehouse_id",
                "STOCK_TRANSFER", "CREATED", "UPDATED", "SUBMITTED", "APPROVED", "CANCELLED", "POSTED"),
        PURCHASE_ORDER("PURCHASE_ORDER_READ", "purchase_orders", "warehouse_id", null, "PURCHASE_ORDER",
                "CREATED", "UPDATED", "SUBMITTED", "APPROVED", "CANCELLED", "COMPLETED"),
        SALES_ORDER("SALES_ORDER_READ", "sales_orders", "warehouse_id", null, "SALES_ORDER",
                "CREATED", "UPDATED", "SUBMITTED", "APPROVED", "CANCELLED", "COMPLETED"),
        GOODS_RECEIPT("GOODS_RECEIPT_READ", "goods_receipts", "warehouse_id", null, "GOODS_RECEIPT",
                "CREATED", "UPDATED", "SUBMITTED", "APPROVED", "CANCELLED", "POSTED"),
        GOODS_ISSUE("GOODS_ISSUE_READ", "goods_issues", "warehouse_id", null, "GOODS_ISSUE",
                "CREATED", "UPDATED", "SUBMITTED", "APPROVED", "CANCELLED", "POSTED"),
        WAREHOUSE("WAREHOUSE_READ", "warehouses", "id", null, "WAREHOUSE",
                "CREATED", "UPDATED", "ACTIVATED", "DEACTIVATED"),
        LOCATION("LOCATION_READ", "locations", "warehouse_id", null, "LOCATION",
                "CREATED", "UPDATED", "ACTIVATED", "DEACTIVATED");

        public final String grant;
        public final String table;
        public final String warehouse;
        public final String destination;
        public final List<String> actions;

        Family(String grant, String table, String warehouse, String destination, String prefix, String... suffixes) {
            this.grant = grant;
            this.table = table;
            this.warehouse = warehouse;
            this.destination = destination;
            this.actions = Arrays.stream(suffixes).map(suffix -> prefix + "_" + suffix).toList();
        }
    }

    public record Filter(Long actorId, String action, Family entityType, Long entityId, Long warehouseId,
                         OffsetDateTime from, OffsetDateTime to, Long beforeId, int limit) {
        public static Filter parse(ReadParameters parameters) {
            Family family;
            String entityType = parameters.text("entityType");
            try {
                family = entityType == null ? null : Family.valueOf(entityType);
            } catch (IllegalArgumentException ex) {
                throw ReadParameters.invalid();
            }
            var action = parameters.text("action");
            if (action != null && Arrays.stream(Family.values()).noneMatch(value ->
                    (family == null || value == family) && value.actions.contains(action))) {
                throw ReadParameters.invalid();
            }
            var from = parameters.timestamp("from");
            var to = parameters.timestamp("to");
            if (from != null && to != null && !from.isBefore(to)) {
                throw ReadParameters.invalid();
            }
            return new Filter(parameters.identifier("actorId"), action, family, parameters.identifier("entityId"),
                    parameters.identifier("warehouseId"), from, to, parameters.identifier("beforeId"),
                    parameters.limit());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Event(long id, OffsetDateTime createdAt, Long actorId, String action, Family entityType,
                        String entityId, long warehouseId, Long destinationWarehouseId) {}

    public record Page(List<Event> events, Long nextBeforeId) {}

    private final OperationalAuditStore store;
    private final PermissionResolver permissions;
    private final WarehouseAccessService access;

    public OperationalAuditQuery(OperationalAuditStore store,
                                 PermissionResolver permissions, WarehouseAccessService access) {
        this.store = store;
        this.permissions = permissions;
        this.access = access;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(Filter filter) {
        var principal = WarehouseAccessService.currentPrincipal();
        var effective = permissions.resolveSession(principal)
                .filter(grants -> grants.permissions().contains("AUDIT_READ"))
                .orElseThrow(() -> new AccessDeniedException("Operational audit access denied"));
        var scope = access.currentScope(effective).warehouseIds();
        if (filter.warehouseId() != null && !scope.contains(filter.warehouseId())) {
            throw new AccessDeniedException("Operational audit warehouse access denied");
        }
        var families = Arrays.stream(Family.values())
                .filter(family -> effective.permissions().contains(family.grant))
                .filter(family -> filter.entityType() == null || family == filter.entityType())
                .filter(family -> filter.action() == null || family.actions.contains(filter.action()))
                .toList();
        if (scope.isEmpty() || families.isEmpty()) {
            return new Page(List.of(), null);
        }
        var events = store.list(filter, families, scope);
        int size = Math.min(filter.limit(), events.size());
        Long next = events.size() > size ? events.get(size - 1).id() : null;
        return new Page(List.copyOf(events.subList(0, size)), next);
    }
}
