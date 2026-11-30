package com.nguyentandung.stockflow.wms.catalog.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class UnitModels {
    private UnitModels() {}

    public record CreateUnit(@NotBlank String code, @NotBlank @Size(max = 120) String name) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown unit catalog field");
        }
    }

    public record UpdateUnit(@NotBlank @Size(max = 120) String name,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown unit catalog field");
        }
    }

    public record ChangeStatus(@NotNull @Pattern(regexp = "ACTIVE|INACTIVE") String status,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown unit catalog field");
        }
    }

    public record CreateConversion(@Positive Long productId, @NotNull @Positive Long fromUnitId,
            @NotNull @Positive Long toUnitId, @NotNull @Positive @Digits(integer = 12, fraction = 12) BigDecimal factor) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown unit catalog field");
        }
    }

    public record UpdateConversion(@NotNull @Positive @Digits(integer = 12, fraction = 12) BigDecimal factor,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown unit catalog field");
        }
    }

    public enum Scope { ALL, GLOBAL, PRODUCT }

    public enum Direction { DIRECT, RECIPROCAL, IDENTITY }

    public record UnitView(long id, String code, String name, MasterStatus status, long version,
            Instant createdAt, Instant updatedAt) {}

    public record ConversionView(long id, Long productId, long fromUnitId, long toUnitId, BigDecimal factor,
            MasterStatus status, long version, Instant createdAt, Instant updatedAt) {}

    public record QuantityView(Long productId, long fromUnitId, long toUnitId, BigDecimal sourceQuantity,
            BigDecimal targetQuantity, Long conversionId, Long conversionVersion, Long definitionProductId,
            BigDecimal factor, Direction direction) {}

    public record CatalogPage<T>(List<T> content, int page, int size, long totalElements) {}
}
