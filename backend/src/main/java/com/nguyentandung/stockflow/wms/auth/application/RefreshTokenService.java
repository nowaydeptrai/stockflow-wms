package com.nguyentandung.stockflow.wms.auth.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import com.nguyentandung.stockflow.wms.auth.domain.RefreshToken;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.auth.infrastructure.RefreshTokenRepository;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserRepository;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import org.springframework.stereotype.Component;

@Component
class RefreshTokenService {
    private static final Duration SESSION_LIFETIME = Duration.ofDays(7);
    private final SecureRandom random = new SecureRandom();
    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final SecurityAudit audit;

    RefreshTokenService(RefreshTokenRepository tokens, UserRepository users, SecurityAudit audit) {
        this.tokens = tokens;
        this.users = users;
        this.audit = audit;
    }

    Issued open(User user, Instant now) {
        return issue(user, UUID.randomUUID(), now.plus(SESSION_LIFETIME).truncatedTo(ChronoUnit.MICROS));
    }

    Rotated rotate(String tokenValue) {
        String hash = hash(tokenValue);
        long userId = tokens.findOwner(hash).orElseThrow(AuthenticationRejected::new);
        // Every mutation for this account takes this lock before reading or updating token rows.
        User user = users.lockById(userId).orElseThrow(AuthenticationRejected::new);
        RefreshToken previous = tokens.findByTokenHash(hash).orElseThrow(AuthenticationRejected::new);
        Instant now = Instant.now();
        if (previous.getRotatedAt() != null && previous.getExpiresAt().isAfter(now)) {
            tokens.revokeFamily(userId, previous.getFamilyId(), now);
            audit.record(userId, "AUTH_REFRESH_REUSE");
            throw new AuthenticationRejected();
        }
        if (!user.canAuthenticate(now) || previous.getRevokedAt() != null
                || !previous.getExpiresAt().isAfter(now.plusSeconds(1))) {
            throw new AuthenticationRejected();
        }
        previous.rotate(now);
        tokens.flush();
        return new Rotated(user, issue(user, previous.getFamilyId(), previous.getExpiresAt()));
    }

    void revokeBrowserFamily(String tokenValue) {
        String hash = hash(tokenValue);
        tokens.findOwner(hash).ifPresent(userId -> {
            users.lockById(userId).orElseThrow(AuthenticationRejected::new);
            Instant now = Instant.now();
            tokens.findByTokenHash(hash).filter(token -> token.getExpiresAt().isAfter(now)).ifPresent(token -> {
                if (tokens.revokeFamily(userId, token.getFamilyId(), now) > 0) {
                    audit.record(userId, "AUTH_LOGOUT");
                }
            });
        });
    }

    void requireCurrentBrowserToken(SessionPrincipal principal, String tokenValue) {
        var token = tokens.findByTokenHash(hash(tokenValue)).orElseThrow(AuthenticationRejected::new);
        if (token.getUser().getId() != principal.userId() || !token.getFamilyId().equals(principal.familyId())
                || token.getRevokedAt() != null || token.getRotatedAt() != null
                || !token.getExpiresAt().isAfter(Instant.now())) {
            throw new AuthenticationRejected();
        }
    }

    private Issued issue(User user, UUID family, Instant expiresAt) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new RefreshToken(user, hash(value), expiresAt, family));
        return new Issued(value, family, expiresAt);
    }

    private String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    record Issued(String value, UUID family, Instant expiresAt) {}

    record Rotated(User user, Issued token) {}
}
