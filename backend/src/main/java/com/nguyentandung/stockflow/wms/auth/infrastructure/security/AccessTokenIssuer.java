package com.nguyentandung.stockflow.wms.auth.infrastructure.security;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
public class AccessTokenIssuer {

    static final Duration LIFETIME = Duration.ofMinutes(15);
    private final JwtEncoder encoder;
    private final SecurityProperties.Jwt settings;

    AccessTokenIssuer(JwtEncoder encoder, SecurityProperties properties) {
        this.encoder = encoder;
        this.settings = properties.jwt();
    }

    public Jwt issue(SessionPrincipal session) {
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(session.getName())
                .issuer(settings.issuer())
                .audience(List.of(settings.audience()))
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(LIFETIME))
                .id(UUID.randomUUID().toString())
                .claim("sid", session.familyId().toString())
                .claim("ver", session.securityVersion())
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims));
    }
}
