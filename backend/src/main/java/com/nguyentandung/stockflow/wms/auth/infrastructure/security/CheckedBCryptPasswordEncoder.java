package com.nguyentandung.stockflow.wms.auth.infrastructure.security;

import java.nio.charset.StandardCharsets;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.util.Assert;

final class CheckedBCryptPasswordEncoder extends BCryptPasswordEncoder {

    private static final int MAX_PASSWORD_BYTES = 72;

    CheckedBCryptPasswordEncoder(int strength) {
        super(strength);
    }

    @Override
    protected String encodeNonNullPassword(String rawPassword) {
        Assert.isTrue(isValidLength(rawPassword), "Password must contain between 1 and 72 UTF-8 bytes");
        return super.encodeNonNullPassword(rawPassword);
    }

    @Override
    protected boolean matchesNonNull(String rawPassword, String encodedPassword) {
        return isValidLength(rawPassword) && super.matchesNonNull(rawPassword, encodedPassword);
    }

    private boolean isValidLength(String password) {
        return !password.isEmpty() && password.length() <= MAX_PASSWORD_BYTES
                && password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES;
    }
}
