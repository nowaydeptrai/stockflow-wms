package com.nguyentandung.stockflow.wms.auth.application;

import java.time.Duration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("stockflow.auth")
public record AccountProtectionProperties(@Min(1) @Max(100) int maxFailedAttempts,
        @NotNull Duration lockDuration, @Min(1) int loginPerMinute, @Min(1) int refreshPerMinute) {
    public AccountProtectionProperties {
        if (lockDuration != null && (lockDuration.isNegative() || lockDuration.isZero())) {
            throw new IllegalArgumentException("Account lock duration must be positive");
        }
    }
}
