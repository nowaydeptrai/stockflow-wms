package com.nguyentandung.stockflow.wms.reporting.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;

public final class OperationsReportModels {
    private OperationsReportModels() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Warehouse(long warehouseId, Long productId, Long baseUnitId, String productStatus,
                            Long locations, Long inactiveLocations, Long stockedSkuCount,
                            BigDecimal physical, BigDecimal reserved, BigDecimal available) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Batch(long warehouseId, long productId, long baseUnitId, long batchId, String productStatus,
                        LocalDate businessDate, LocalDate expiresOn, String expiryStatus, boolean zeroStock,
                        BigDecimal physical, BigDecimal reserved, BigDecimal available) {}

    public record Progress(long sessions, long openSessions, long completedSessions, long cancelledSessions,
                           long coordinates, long observed, long countedZero, long uncounted, long expiredUnobserved) {}
    public record Variance(long priorAttempts, long staleObservations, long unreviewedObservations, long zero, long nonzero) {}
    public record Corrections(long pending, long completed, long cancelled, long replaced, long outstanding, long unverified) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Count(long warehouseId, Long sessionId, String mode, String status, Long coordinateId,
                        Long locationId, Long productId, Long baseUnitId, Long batchId, String observationStatus,
                        BigDecimal observedQuantity, Long previousCoordinateId, BigDecimal expectedQuantity,
                        BigDecimal reviewedVariance, String varianceStatus, Progress progress,
                        Variance variance, Corrections corrections) {}
}
