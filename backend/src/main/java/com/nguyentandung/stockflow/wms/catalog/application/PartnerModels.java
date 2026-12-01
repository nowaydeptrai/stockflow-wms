package com.nguyentandung.stockflow.wms.catalog.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;

public final class PartnerModels {
    private PartnerModels() {}

    public record CreatePartner(
            @NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9._-]{0,59}") String code,
            @NotBlank @Size(max = 200) String name, @Email @Size(max = 254) String email,
            @Size(max = 40) String phone, @Size(max = 2000) String address) {
        public CreatePartner {
            code = canonicalCode(code);
            name = clean(name, false);
            email = clean(email, false);
            phone = clean(phone, false);
            address = clean(address, true);
        }

        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown partner field");
        }

        @Override
        public String toString() {
            return "CreatePartner[contact fields redacted]";
        }
    }

    public record UpdatePartner(@NotBlank @Size(max = 200) String name, @Email @Size(max = 254) String email,
            @Size(max = 40) String phone, @Size(max = 2000) String address,
            @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0)
            @DecimalMax("9223372036854775807") BigDecimal version) {
        public UpdatePartner {
            name = clean(name, false);
            email = clean(email, false);
            phone = clean(phone, false);
            address = clean(address, true);
        }

        @JsonAnySetter
        void unknownField(String name, Object value) {
            throw new IllegalArgumentException("Unknown partner field");
        }

        @Override
        public String toString() {
            return "UpdatePartner[contact fields redacted]";
        }
    }

    public record PartnerView(long id, String code, String name, String email, String phone, String address,
            MasterStatus status, long version, Instant createdAt, Instant updatedAt) {
        @Override
        public String toString() {
            return "PartnerView[id=" + id + ", status=" + status + ", version=" + version + "]";
        }
    }

    private static String canonicalCode(String raw) {
        String code = clean(raw, false);
        if (code == null) {
            return null;
        }
        // Validate the original alphabet before uppercasing to avoid Unicode case expansions.
        if (!code.chars().allMatch(c -> c < 128)) {
            throw new IllegalArgumentException("Invalid partner code");
        }
        return code.toUpperCase(Locale.ROOT);
    }

    static String clean(String value, boolean multiline) {
        if (value == null) {
            return null;
        }
        if (value.codePoints().anyMatch(cp -> Character.getType(cp) == Character.SURROGATE
                || (Character.isISOControl(cp) && !(multiline && (cp == '\r' || cp == '\n' || cp == '\t'))))) {
            throw new IllegalArgumentException("Invalid partner text");
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
