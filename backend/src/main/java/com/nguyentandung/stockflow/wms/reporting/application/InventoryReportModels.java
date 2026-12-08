package com.nguyentandung.stockflow.wms.reporting.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

public final class InventoryReportModels {
    private InventoryReportModels() {}
    public record Page<T>(Instant generatedAt, List<T> rows, String nextCursor) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Quantity(long warehouseId, Long productId, Long baseUnitId, BigDecimal physical,
                           BigDecimal reserved, BigDecimal available, Long stockedSkuCount, String evidence) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Valuation(long warehouseId, Long productId, BigDecimal physical, String inventoryValue,
                            String averageCost, String currency, long missingPools, long discrepancies,
                            String evidence) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Movement(long warehouseId, Long productId, Long baseUnitId, Long movementId, Long locationId,
                           Long batchId, String movementType, OffsetDateTime postedAt, String sourceType,
                           Long sourceId, Long sourceLineId, long movementCount, BigDecimal signedQuantity,
                           String evidence, String valueDelta, String currency, String financialEvidence) {}
}
