package com.nguyentandung.stockflow.wms.stocktaking.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.shared.request.ExactIdentifier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import com.nguyentandung.stockflow.wms.adjustment.application.StockAdjustmentModels.ExplicitCostDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class StocktakingModels {
    private StocktakingModels() {}

    public enum Mode { FULL, TARGETED }

    public record Coordinate(@ExactIdentifier @NotNull @Positive Long locationId,
                             @ExactIdentifier @NotNull @Positive Long productId,
                             @ExactIdentifier @Positive Long batchId) {}

    public record Create(@ExactIdentifier @NotNull @Positive Long warehouseId, @NotNull Mode mode,
                         @Size(max = 200) List<@NotNull @Valid Coordinate> coordinates) {}

    public record Extend(@ExactIdentifier @NotNull @PositiveOrZero Long version,
                         @NotNull @Valid Coordinate coordinate, @NotBlank @Size(max = 200) String reason) {}

    public record Open(@ExactIdentifier @NotNull @PositiveOrZero Long version) {}

    public record Observe(@ExactIdentifier @NotNull @PositiveOrZero Long version,
                          @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal quantity,
                          @NotBlank @Size(max = 200) String evidence) {}

    public record Reason(@ExactIdentifier @NotNull @PositiveOrZero Long version,
                         @NotBlank @Size(max = 200) String reason) {}

    public record Correction(@ExactIdentifier @NotNull @PositiveOrZero Long version,
                             @JsonDeserialize(using = ExplicitCostDeserializer.class)
                             @Positive @Digits(integer = 14, fraction = 6) BigDecimal positiveUnitCost) {}

    public record CorrectionReceipt(UUID operationId, long coordinateId, long adjustmentId,
                                    long adjustmentLineId, long sessionVersion) {}

    public record Review(long coordinateId, long reviewedBy, BigDecimal variance, long sessionVersion) {}

    public record Session(long id, long warehouseId, Mode mode, long version, long createdBy,
                          OffsetDateTime createdAt, String status) {}

    public record Line(long id, long locationId, long productId, Long batchId, long baseUnitId,
                       String status, OffsetDateTime openedAt, OffsetDateTime observedAt, Long observedBy,
                       BigDecimal observedQuantity,
                       @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal expectedQuantity,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Long previousCoordinateId,
                       @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal reviewedVariance) {}

    public record Detail(Session session, List<Line> coordinates) {}
}
