package com.nguyentandung.stockflow.wms.warehouse.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

public final class WarehouseModels {
    private WarehouseModels() {}

    public record CreateWarehouse(
            @NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9._-]{0,59}") String code,
            @NotBlank @Size(max = 160) String name, @Size(max = 2000) String address) {
        public CreateWarehouse {
            code = normalizeCode(code);
            name = clean(name, false);
            address = clean(address, true);
        }

        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown warehouse field");
        }

        @Override
        public String toString() {
            return "CreateWarehouse[code=" + code + "]";
        }
    }

    public record UpdateWarehouse(@NotBlank @Size(max = 160) String name, @Size(max = 2000) String address,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        public UpdateWarehouse {
            name = clean(name, false);
            address = clean(address, true);
        }

        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown warehouse field");
        }

        @Override
        public String toString() {
            return "UpdateWarehouse[version=" + version + "]";
        }
    }

    public record ChangeStatus(@NotNull @Pattern(regexp = "ACTIVE|INACTIVE") String status,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown warehouse field");
        }
    }

    public record WarehouseView(long id, String code, String name, String address, MasterStatus status,
            long version, Instant createdAt, Instant updatedAt) {
        @Override
        public String toString() {
            return "WarehouseView[id=" + id + ", status=" + status + ", version=" + version + "]";
        }
    }

    public record WarehousePage(List<WarehouseView> content, int page, int size, long totalElements) {}

    static String normalizeCode(String raw) {
        String code = clean(raw, false);
        if (code != null && !code.chars().allMatch(c -> c < 128)) {
            throw new IllegalArgumentException("Invalid warehouse or location code");
        }
        return code == null ? null : code.toUpperCase(Locale.ROOT);
    }

    static String clean(String raw, boolean multiline) {
        if (raw == null) {
            return null;
        }
        if (raw.codePoints().anyMatch(cp -> Character.getType(cp) == Character.SURROGATE
                || (Character.isISOControl(cp) && !(multiline && (cp == '\r' || cp == '\n' || cp == '\t'))))) {
            throw new IllegalArgumentException("Invalid warehouse text");
        }
        String value = raw.strip();
        return value.isEmpty() ? null : value;
    }
}
