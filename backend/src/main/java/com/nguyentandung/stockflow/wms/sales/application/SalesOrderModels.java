package com.nguyentandung.stockflow.wms.sales.application;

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
import tools.jackson.databind.annotation.JsonDeserialize;

public final class SalesOrderModels {
    private SalesOrderModels() {}

    public record Create(@ExactIdentifier @NotNull @Positive Long warehouseId,
                         @ExactIdentifier @NotNull @Positive Long customerId,
                         LocalDate requestedDeliveryOn, @Size(max = 2000) String note,
                         @Size(max = 200) List<@NotNull @Valid LineChange> lines) {
        @JsonAnySetter
        void unknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown sales order field");
        }
    }

    public record Update(@NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
                         @DecimalMax("9223372036854775807") BigDecimal version,
                         @ExactIdentifier @Positive Long warehouseId,
                         @ExactIdentifier @Positive Long customerId, LocalDate requestedDeliveryOn,
                         @Size(max = 2000) String note, Boolean clearRequestedDeliveryOn, Boolean clearNote,
                         @Size(max = 200) List<@NotNull @Valid LineChange> lines,
                         @JsonDeserialize(contentUsing = ExactIdentifierDeserializer.class)
                         @Size(max = 200) List<@NotNull @Positive Long> removeLineIds) {
        @JsonAnySetter
        void unknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown sales order field");
        }
    }

    public record LineChange(@ExactIdentifier @Positive Long id, @ExactIdentifier @Positive Long productId,
                             @ExactIdentifier @Positive Long orderUnitId,
                             @Positive @Digits(integer = 14, fraction = 6) BigDecimal quantity,
                             @Positive @Digits(integer = 14, fraction = 6) BigDecimal unitPrice) {
        @JsonAnySetter
        void unknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown sales order line field");
        }

        @Override
        public String toString() {
            return "SalesOrderLineChange[id=" + id + "]";
        }
    }

    public record Filter(Long warehouseId, Long customerId, DocumentStatus status, String code,
                         Instant createdFrom, Instant createdBefore, int page, int size, String sort) {}

    public record Transition(@NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
                             @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown sales order transition field");
        }
    }

    public record Cancel(@NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
                         @DecimalMax("9223372036854775807") BigDecimal version,
                         @NotBlank @Size(max = 500) String reason) {
        @JsonAnySetter
        void unknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown sales order cancellation field");
        }

        @Override
        public String toString() {
            return "SalesOrderCancel[version=" + version + "]";
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Header(long id, String code, DocumentStatus status, long warehouseId, long customerId,
                         LocalDate requestedDeliveryOn, String note, long version,
                         Instant createdAt, Instant updatedAt, String currency) {
        @Override
        public String toString() {
            return "SalesOrderHeader[id=" + id + "]";
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Line(long id, long productId, long orderUnitId, long baseUnitId, BigDecimal quantity,
                       BigDecimal baseQuantity, Long conversionId, Long conversionVersion,
                       BigDecimal conversionFactor, String conversionDirection, BigDecimal unitPrice) {
        @Override
        public String toString() {
            return "SalesOrderLine[id=" + id + "]";
        }
    }

    public record Detail(Header order, List<Line> lines) {}

    public record Page(List<Header> content, int page, int size, long totalElements) {}
}
