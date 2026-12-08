package com.nguyentandung.stockflow.wms.stocktaking.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.reconciliation.application.ReconciliationModels.Outcome;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.stocktaking.infrastructure.StocktakingInvestigationStore;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StocktakingInvestigation {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Header(long id, long warehouseId, long createdBy, OffsetDateTime createdAt, String status,
                         Long closedBy, OffsetDateTime closedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Attempt(long id, Long previousCoordinateId, boolean latest, long locationId, long productId,
                          Long batchId, long baseUnitId, long addedBy, OffsetDateTime openedAt, Long openedBy,
                          OffsetDateTime observedAt, Long observedBy, BigDecimal observedQuantity,
                          Long reviewedBy, OffsetDateTime reviewedAt, BigDecimal expectedQuantity, BigDecimal variance,
                          Outcome outcome) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Correction(long coordinateId, UUID operationId, UUID replacesOperationId, Long adjustmentId,
                             Long adjustmentLineId, Long admittedVersion, Long createdBy, OffsetDateTime createdAt,
                             String adjustmentStatus, Long cancelledBy, OffsetDateTime cancelledAt,
                             String reconciliationPath, String movementsPath, Outcome outcome) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Attempts(List<Attempt> events, Long nextAfterId) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Corrections(Outcome outcome, List<Correction> events, Long nextAfterAdjustmentId) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(Header session, Outcome observationOutcome, Attempts attempts, Corrections corrections) {}

    private final StocktakingInvestigationStore store;
    private final WarehouseAccessService access;
    private final PermissionResolver permissions;

    public StocktakingInvestigation(StocktakingInvestigationStore store, WarehouseAccessService access,
                                    PermissionResolver permissions) {
        this.store = store;
        this.access = access;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Result get(long id, Long afterAttempt, Long afterCorrection, int limit, boolean showExpected) {
        var actor = WarehouseAccessService.currentPrincipal();
        var effective = permissions.resolveSession(actor)
                .filter(grants -> grants.permissions().contains("STOCKTAKING_READ"))
                .orElseThrow(() -> new AccessDeniedException("Stocktaking investigation access denied"));
        if (showExpected && !effective.permissions().contains("STOCKTAKING_REVIEW")) {
            throw new AccessDeniedException("Expected quantity access denied");
        }
        boolean allowCorrections = effective.permissions().contains("STOCK_ADJUSTMENT_READ");
        if (afterCorrection != null && !allowCorrections) {
            throw new AccessDeniedException("Correction history access denied");
        }
        var scope = access.currentScope(effective).warehouseIds();
        var header = (scope.isEmpty() ? java.util.Optional.<Header>empty() : store.header(id, scope))
                .orElseThrow(() -> new ResourceNotFoundException("Stocktaking session not found"));
        var outcome = store.observationOutcome(id, header.status().equals("CANCELLED"));
        var attempts = store.attempts(id, afterAttempt == null ? 0 : afterAttempt, limit + 1, showExpected);
        var attemptPage = new Attempts(List.copyOf(attempts.subList(0, Math.min(attempts.size(), limit))),
                attempts.size() > limit ? attempts.get(limit - 1).id() : null);
        Corrections corrections = null;
        if (allowCorrections) {
            boolean includeEconomicLinks = effective.permissions().contains("INVENTORY_READ");
            var linked = store.corrections(id, header.status(), afterCorrection == null ? 0 : afterCorrection, limit + 1,
                    includeEconomicLinks);
            int size = Math.min(linked.size(), limit);
            Long next = linked.size() > size ? linked.get(size - 1).adjustmentId() : null;
            corrections = new Corrections(store.correctionOutcome(id, header.status()),
                    linked.subList(0, size).stream().map(StocktakingInvestigationStore.CorrectionRow::event).toList(), next);
        }
        return new Result(header, outcome, attemptPage, corrections);
    }
}
