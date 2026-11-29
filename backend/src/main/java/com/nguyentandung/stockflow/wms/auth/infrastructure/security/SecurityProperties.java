package com.nguyentandung.stockflow.wms.auth.infrastructure.security;

import java.time.Duration;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("stockflow.security")
public record SecurityProperties(@Valid @NotNull Jwt jwt, @Min(10) @Max(16) int bcryptStrength,
        List<String> allowedOrigins) {

    public record Jwt(@NotBlank String privateKeyPath, @NotBlank String publicKeyPath,
            @NotBlank String issuer, @NotBlank String audience, @NotNull Duration clockSkew) {

        public Jwt {
            if (clockSkew != null && (clockSkew.isNegative() || clockSkew.compareTo(Duration.ofMinutes(1)) > 0)) {
                throw new IllegalArgumentException("JWT clock skew must be between zero and one minute");
            }
        }
    }
}
