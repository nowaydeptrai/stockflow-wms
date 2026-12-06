package com.nguyentandung.stockflow.wms.issuing.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.request.ExactIdentifier;
import com.nguyentandung.stockflow.wms.shared.request.ExactIdentifierDeserializer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class GoodsIssueModels {
    private GoodsIssueModels() {}

    public record Create(@ExactIdentifier @NotNull @Positive Long salesOrderId, Instant issuedAt,
                         @Size(max = 2000) String note, @Size(max = 200) List<@NotNull @Valid Change> lines) {
        @JsonAnySetter void unknown(String name, Object value) { throw invalid(); }
    }

    public record Edit(@NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
                       @DecimalMax("9223372036854775807") BigDecimal version, Instant issuedAt,
                       @Size(max = 2000) String note, Boolean clearIssuedAt, Boolean clearNote,
                       @Size(max = 200) List<@NotNull @Valid Change> lines,
                       @JsonDeserialize(contentUsing = ExactIdentifierDeserializer.class)
                       @Size(max = 200) List<@NotNull @Positive Long> removeLineIds) {
        @JsonAnySetter void unknown(String name, Object value) { throw invalid(); }
    }

    public record Change(@ExactIdentifier @Positive Long id, @Size(max = 4096) String credential,
                         @ExactIdentifier @NotNull @Positive Long enteredUnitId,
                         @NotNull @Positive @Digits(integer = 14, fraction = 6) BigDecimal enteredQuantity) {
        @JsonAnySetter void unknown(String name, Object value) { throw invalid(); }
        @Override public String toString() { return "GoodsIssueChange[id=" + id + "]"; }
    }

    public record Submit(@NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
                         @DecimalMax("9223372036854775807") BigDecimal version,
                         @JsonDeserialize(contentUsing = ExactIdentifierDeserializer.class)
                         @Size(max = 200) List<@NotNull @Positive Long> reviewedPackagingLineIds) {
        @JsonAnySetter void unknown(String name, Object value) { throw invalid(); }
    }

    public record Select(@ExactIdentifier @NotNull @Positive Long recipientUserId) {
        @JsonAnySetter void unknown(String name, Object value) { throw invalid(); }
    }

    public record Selection(String credential, Instant expiresAt, long salesOrderLineId, long productId,
                            long locationId, Long batchId, BigDecimal baseQuantity) {
        @Override public String toString() { return "GoodsIssueSelection[expiresAt=" + expiresAt + "]"; }
    }

    public record Filter(Long warehouseId, Long salesOrderId, Long customerId, DocumentStatus status, String code,
                         Instant createdFrom, Instant createdBefore, int page, int size, String sort) {}
    public record Header(long id, String code, DocumentStatus status, long warehouseId, Long salesOrderId,
                         Long customerId, Instant issuedAt, String note, long version,
                         Instant createdAt, Instant updatedAt, boolean trustedClaims) {}
    public record Snapshot(long enteredUnitId, long baseUnitId, BigDecimal enteredQuantity, BigDecimal baseQuantity,
                           Long conversionId, Long conversionVersion, BigDecimal factor, String direction) {}
    public record Line(long id, Long salesOrderLineId, long productId, long locationId, Long batchId,
                       BigDecimal baseQuantity, Long reservationId, boolean liveClaim, Snapshot conversion) {}
    public record Detail(Header issue, List<Line> lines, List<Long> packagingReviewRequired) {}
    public record Page(List<Header> content, int page, int size, long totalElements) {}

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Unknown goods issue field");
    }
}
