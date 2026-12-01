package com.nguyentandung.stockflow.wms.catalog.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

public final class BarcodeModels {
    private BarcodeModels() {}

    public record CreateBarcode(@NotNull JsonNode barcode) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown barcode field");
        }
    }

    public record UpdateBarcode(@NotNull JsonNode barcode,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown barcode field");
        }
    }

    public record BarcodeView(long id, long productId, String barcode, MasterStatus status, long version,
            Instant createdAt, Instant updatedAt) {}

    public record LookupView(long barcodeId, String barcode, long productId, String sku, String name,
            MasterStatus productStatus, long baseUnitId, String baseUnitCode, boolean trackBatch, boolean trackExpiry) {}
}
