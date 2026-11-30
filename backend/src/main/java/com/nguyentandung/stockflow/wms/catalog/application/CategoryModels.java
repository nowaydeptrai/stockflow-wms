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

public final class CategoryModels {
    private CategoryModels() {}

    public record CreateCategory(@NotBlank String code, @NotBlank @Size(max = 160) String name,
            @Positive Long parentId) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown category field");
        }
    }

    public record UpdateCategory(@NotBlank @Size(max = 160) String name, @Positive Long parentId,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown category field");
        }
    }

    public record ChangeCategoryStatus(@NotNull @Pattern(regexp = "ACTIVE|INACTIVE") String status,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown category field");
        }
    }

    public record CategoryView(long id, String code, String name, Long parentId, MasterStatus status,
            long version, Instant createdAt, Instant updatedAt) {}

    public record CategoryPage(List<CategoryView> content, int page, int size, long totalElements) {}

    public record CategoryNode(CategoryView category, List<CategoryNode> children) {}
}
