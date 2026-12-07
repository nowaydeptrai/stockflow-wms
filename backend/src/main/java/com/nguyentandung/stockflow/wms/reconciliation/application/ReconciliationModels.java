package com.nguyentandung.stockflow.wms.reconciliation.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ReconciliationModels {
    private ReconciliationModels() {}

    public enum Family { STOCK_TRANSFER, STOCK_ADJUSTMENT }

    public enum Outcome {
        VERIFIED, INSUFFICIENT_EVIDENCE, DISCREPANCY;

        Outcome combine(Outcome other) {
            return ordinal() >= other.ordinal() ? this : other;
        }
    }

    public record Result(long documentId, DocumentStatus status, Outcome reconciliationStatus,
                         List<Line> lines, List<Movement> movements, Long nextAfterId) {}
    public record Line(long id, Outcome status, List<Leg> legs) {}
    public record Leg(String movementType, BigDecimal expectedSignedQuantity, BigDecimal verifiedSignedQuantity,
                      Outcome status, @JsonInclude(JsonInclude.Include.NON_NULL) Financial financial) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Financial(String currency, BigDecimal valueDelta, Outcome financialEvidenceStatus) {}
    public record Movement(long movementId, long lineId, String movementType, long warehouseId,
                           long locationId, BigDecimal signedBaseQuantity, Instant postedAt) {}
}
