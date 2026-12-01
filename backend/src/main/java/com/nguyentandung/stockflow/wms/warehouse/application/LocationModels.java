package com.nguyentandung.stockflow.wms.warehouse.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class LocationModels {
    private LocationModels() {}

    public record CreateLocation(
            @NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9._-]{0,59}") String code,
            @NotBlank @Size(max = 160) String name) {
        public CreateLocation {
            code = WarehouseModels.normalizeCode(code);
            name = WarehouseModels.clean(name, false);
        }

        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown location field");
        }
    }

    public record UpdateLocation(@NotBlank @Size(max = 160) String name,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        public UpdateLocation {
            name = WarehouseModels.clean(name, false);
        }

        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown location field");
        }
    }

    public record LocationView(long id, long warehouseId, String code, String name, MasterStatus status,
            long version, Instant createdAt, Instant updatedAt) {}

    public record LocationPage(List<LocationView> content, int page, int size, long totalElements) {}
}
