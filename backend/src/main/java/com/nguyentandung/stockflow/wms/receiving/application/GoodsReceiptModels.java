package com.nguyentandung.stockflow.wms.receiving.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class GoodsReceiptModels {
    private GoodsReceiptModels() {}

    public record Create(@NotNull @Positive Long purchaseOrderId, Instant receivedAt,
                         @Size(max = 2000) String note, @Size(max = 200) List<@NotNull @Valid LineInput> lines) {
        @JsonAnySetter
        void unknown(String field, Object value) {
            throw new IllegalArgumentException("Unknown goods receipt field");
        }
    }

    public record Edit(@NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
                       @DecimalMax("9223372036854775807") BigDecimal version,
                       Instant receivedAt, @Size(max = 2000) String note, Boolean clearReceivedAt, Boolean clearNote,
                       @Size(max = 200) List<@NotNull @Valid LineInput> lines,
                       @Size(max = 200) List<@NotNull @Positive Long> removeLineIds) {
        @JsonAnySetter
        void unknown(String field, Object value) {
            throw new IllegalArgumentException("Unknown goods receipt edit field");
        }
    }

    public record LineInput(@Positive Long id, @NotNull @Positive Long purchaseOrderLineId,
                            @NotNull @Positive Long locationId, @Positive Long batchId,
                            @NotNull @Positive Long enteredUnitId,
                            @NotNull @Positive @Digits(integer = 14, fraction = 6) BigDecimal enteredQuantity) {
        @JsonAnySetter
        void unknown(String field, Object value) {
            throw new IllegalArgumentException("Unknown receipt line field");
        }
    }

    public record Submit(@NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
                         @DecimalMax("9223372036854775807") BigDecimal version,
                         @Size(max = 200) List<@NotNull @Positive Long> reviewedPackagingLineIds) {
        @JsonAnySetter
        void unknown(String field, Object value) {
            throw new IllegalArgumentException("Unknown receipt submission field");
        }
    }

    public record Filter(Long warehouseId, Long supplierId, Long purchaseOrderId, DocumentStatus status,
                         String code, Instant createdFrom, Instant createdBefore, int page, int size, String sort) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Header(long id, String code, DocumentStatus status, long warehouseId, long supplierId,
                         long purchaseOrderId, Instant receivedAt, String note, long version,
                         Instant createdAt, Instant updatedAt, String currency) {
        @Override
        public String toString() { return "GoodsReceiptHeader[id=" + id + "]"; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Line(long id, long purchaseOrderLineId, long productId, long locationId, Long batchId,
                       Snapshot conversion, BigDecimal baseUnitCost, boolean postingBlockedByExpiry) {
        @Override
        public String toString() { return "GoodsReceiptLine[id=" + id + "]"; }
    }

    public record Snapshot(long enteredUnitId, long baseUnitId, BigDecimal enteredQuantity, BigDecimal baseQuantity,
                           Long conversionId, Long conversionVersion, BigDecimal factor, String direction) {}

    public record PackagingReview(long receiptLineId, long orderUnitId, BigDecimal orderFactor,
                                  String orderDirection) {}

    public record Detail(Header receipt, List<Line> lines, List<PackagingReview> packagingReviewRequired) {}

    public record Page(List<Header> content, int page, int size, long totalElements) {}
}
