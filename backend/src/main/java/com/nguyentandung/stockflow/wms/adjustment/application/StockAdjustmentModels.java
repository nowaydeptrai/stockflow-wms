package com.nguyentandung.stockflow.wms.adjustment.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.request.ExactIdentifier;
import com.nguyentandung.stockflow.wms.shared.request.ExactIdentifierDeserializer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class StockAdjustmentModels {
    private StockAdjustmentModels() {}

    public record Create(@ExactIdentifier @NotNull @Positive Long warehouseId,
                         LocalDate documentDate, @Size(max = 2000) String note,
                         @NotBlank @Size(max = 500) String reason,
                         @Size(max = 200) List<@NotNull @Valid LineInput> lines) {
        @JsonAnySetter void unknown(String field, Object value) { throw unknownField(); }
    }

    public record Patch(@ExactIdentifier @NotNull @PositiveOrZero Long version,
                        LocalDate documentDate, @Size(max = 2000) String note, @Size(max = 500) String reason,
                        Boolean clearDocumentDate,
                        Boolean clearNote, @Size(max = 200) List<@NotNull @Valid LineInput> lines,
                        @JsonDeserialize(contentUsing = ExactIdentifierDeserializer.class)
                        @Size(max = 200) List<@NotNull @Positive Long> removeLineIds) {
        @JsonAnySetter void unknown(String field, Object value) { throw unknownField(); }
    }

    public record Transition(@ExactIdentifier @NotNull @PositiveOrZero Long version) {
        @JsonAnySetter void unknown(String field, Object value) { throw unknownField(); }
    }

    public record Cancel(@ExactIdentifier @NotNull @PositiveOrZero Long version,
                         @NotBlank @Size(max = 500) String reason) {
        @JsonAnySetter void unknown(String field, Object value) { throw unknownField(); }
    }

    public record LineInput(@ExactIdentifier @Positive Long id,
                            @ExactIdentifier @NotNull @Positive Long locationId,
                            @ExactIdentifier @NotNull @Positive Long productId,
                            @ExactIdentifier @Positive Long batchId,
                            @ExactIdentifier @NotNull @Positive Long enteredUnitId,
                            @NotNull @Positive @Digits(integer = 14, fraction = 6) BigDecimal enteredQuantity,
                            @NotNull Direction direction, @NotBlank @Size(max = 200) String evidenceReference,
                            @JsonDeserialize(using = ExplicitCostDeserializer.class) @Digits(integer = 14, fraction = 6)
                            @Positive BigDecimal positiveUnitCost) {
        @JsonAnySetter void unknown(String field, Object value) { throw unknownField(); }
    }

    private static IllegalArgumentException unknownField() {
        return new IllegalArgumentException("Unknown adjustment request field");
    }

    public static final class ExplicitCostDeserializer extends ValueDeserializer<BigDecimal> {
        @Override
        public BigDecimal deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.hasToken(JsonToken.VALUE_NUMBER_INT) || parser.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
                return parser.getDecimalValue();
            }
            return context.reportInputMismatch(BigDecimal.class, "Expected a numeric base-unit cost");
        }

        @Override
        public BigDecimal getNullValue(DeserializationContext context) {
            return context.reportInputMismatch(BigDecimal.class, "Omit base-unit cost on a decrease");
        }

        @Override
        public BigDecimal getAbsentValue(DeserializationContext context) {
            return null;
        }
    }

    public record Filter(Long warehouseId, DocumentStatus status,
                         String code, int page, int size, String sort) {}
    public record Document(long id, String code, DocumentStatus status, long version, Instant createdAt, Instant updatedAt,
                           LocalDate documentDate, String note, long warehouseId, String reason,
                           long createdBy, Long submittedBy, Instant submittedAt, Long approvedBy, Instant approvedAt,
                           Long cancelledBy, Instant cancelledAt, String cancellationReason) {}
    public record Conversion(Long id, Long version, String direction, BigDecimal factor) {}
    public record Line(long id, long locationId, long productId, Long batchId,
                       long enteredUnitId, BigDecimal enteredQuantity, long baseUnitId, BigDecimal baseQuantity,
                       Conversion conversion, Direction direction, String evidenceReference,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Financial financial) {
        public Line withoutFinancial() {
            return new Line(id, locationId, productId, batchId, enteredUnitId, enteredQuantity, baseUnitId,
                    baseQuantity, conversion, direction, evidenceReference, null);
        }
    }
    public enum Direction { INCREASE, DECREASE }
    public record Financial(String currency, BigDecimal positiveUnitCost) {}
    public record Detail(Document document, List<Line> lines) {}
    public record Summary(long id, DocumentStatus status, long version) {}
    public record Page(List<Document> content, int page, int size, long totalElements) {}
    public record Posted(UUID operationId, long documentId, DocumentStatus status, long version, Instant postedAt,
                         List<PostedLine> lines) {}
    public record PostedLine(long id, List<PostedMovement> movements) {}
    public record PostedMovement(long movementId, String movementType, long warehouseId, long locationId,
                                 BigDecimal signedBaseQuantity) {}
}
