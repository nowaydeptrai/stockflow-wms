package com.nguyentandung.stockflow.wms.auth.application;

import java.time.Instant;

public record LoginResponse(String accessToken, String tokenType, Instant accessTokenExpiresAt,
        String refreshToken, Instant refreshTokenExpiresAt, CurrentUserResponse user) {
    @Override
    public String toString() {
        return "LoginResponse[credentials redacted]";
    }
}
