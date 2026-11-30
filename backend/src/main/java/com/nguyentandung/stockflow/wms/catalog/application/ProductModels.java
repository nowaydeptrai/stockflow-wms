package com.nguyentandung.stockflow.wms.catalog.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.validation.constraints.*;

public final class ProductModels {
    private ProductModels() {}

    public record CreateProduct(@NotBlank String sku, @NotBlank @Size(max = 200) String name,
            @Positive Long categoryId, @NotNull @Positive Long baseUnitId, Boolean trackBatch, Boolean trackExpiry,
            @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal minStock,
            @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal maxStock,
            @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal costPrice,
            @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal salePrice) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown product field");
        }
    }

    public record UpdateProduct(@NotBlank @Size(max = 200) String name, @Positive Long categoryId,
            @NotNull @Positive Long baseUnitId, @NotNull Boolean trackBatch, @NotNull Boolean trackExpiry,
            @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal minStock,
            @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal maxStock,
            @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal costPrice,
            @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal salePrice,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown product field");
        }
    }

    public record ProductView(long id, String sku, String name, Long categoryId, long baseUnitId,
            boolean trackBatch, boolean trackExpiry, BigDecimal minStock, BigDecimal maxStock,
            @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal costPrice,
            @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal salePrice, MasterStatus status, long version,
            Instant createdAt, Instant updatedAt) {}

    public record ProductPage(List<ProductView> content, int page, int size, long totalElements) {}
}
