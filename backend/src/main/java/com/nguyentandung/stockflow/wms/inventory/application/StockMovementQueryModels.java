package com.nguyentandung.stockflow.wms.inventory.application;

import com.nguyentandung.stockflow.wms.inventory.domain.MovementType;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public final class StockMovementQueryModels {
    private StockMovementQueryModels() {}

    public enum Direction { IN, OUT }
    public enum ReconciliationStatus { RECONCILED, DISCREPANCY, INSUFFICIENT_HISTORY }

    public record Filter(Long productId, Long warehouseId, Long locationId, Long batchId, MovementType movementType,
                         Direction direction, OffsetDateTime postedFrom, OffsetDateTime postedBefore,
                         DocumentType sourceType, Long sourceId, Long sourceLineId, String postingKey) {}

    public record View(long id, long productId, long warehouseId, long locationId, Long batchId,
                       MovementType movementType, Direction direction, BigDecimal quantity, OffsetDateTime postedAt,
                       DocumentType sourceType, Long sourceId, Long sourceLineId, String postingKey,
                       Conversion conversion, Boolean reservationBacked) {}

    public record Conversion(BigDecimal originalQuantity, long originalUnitId, long baseUnitId,
                             Long definitionId, Long definitionVersion, BigDecimal factor, String direction) {}

    public record Reconciliation(ReconciliationStatus status, BigDecimal physical, BigDecimal ledgerNet,
                                 BigDecimal expectedPhysical, BigDecimal reserved, BigDecimal activeReservations,
                                 BigDecimal valuationQuantity, long inconsistentReservationBalances,
                                 long movementsWithoutEvidence) {}
}
