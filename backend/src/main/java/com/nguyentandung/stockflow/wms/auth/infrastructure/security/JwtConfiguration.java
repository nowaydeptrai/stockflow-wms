package com.nguyentandung.stockflow.wms.auth.infrastructure.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.Duration;
import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration(proxyBeanMethods = false)
class JwtConfiguration {

    @Bean
    KeyPair jwtKeyPair(SecurityProperties properties) {
        SecurityProperties.Jwt jwt = properties.jwt();
        try (var publicPem = Files.newInputStream(Path.of(jwt.publicKeyPath()));
                var privatePem = Files.newInputStream(Path.of(jwt.privateKeyPath()))) {
            RSAPublicKey publicKey = RsaKeyConverters.x509().convert(publicPem);
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(privatePem);
            if (publicKey == null || publicKey.getModulus().bitLength() < 2048
                    || !(privateKey instanceof RSAPrivateCrtKey crtKey)
                    || !publicKey.getModulus().equals(crtKey.getModulus())
                    || !publicKey.getPublicExponent().equals(crtKey.getPublicExponent())) {
                throw new IllegalStateException("JWT requires a matching RSA key pair of at least 2048 bits");
            }
            return new KeyPair(publicKey, privateKey);
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to load JWT RSA keys from the configured PEM files");
        }
    }

    @Bean
    JwtEncoder jwtEncoder(KeyPair jwtKeyPair) {
        return NimbusJwtEncoder.withKeyPair((RSAPublicKey) jwtKeyPair.getPublic(),
                (RSAPrivateKey) jwtKeyPair.getPrivate()).build();
    }

    @Bean
    JwtDecoder jwtDecoder(KeyPair jwtKeyPair, SecurityProperties properties) {
        SecurityProperties.Jwt jwt = properties.jwt();
        var decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) jwtKeyPair.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtClaimValidator<>(JwtClaimNames.EXP, expiration -> expiration != null),
                new JwtTimestampValidator(jwt.clockSkew()),
                new JwtIssuerValidator(jwt.issuer()),
                new JwtAudienceValidator(jwt.audience()),
                new JwtClaimValidator<Object>(JwtClaimNames.JTI, JwtConfiguration::validTokenId),
                token -> validateLifetime(token, jwt.clockSkew())));
        return decoder;
    }

    private static OAuth2TokenValidatorResult validateLifetime(Jwt token, Duration clockSkew) {
        Instant issued = token.getIssuedAt();
        Instant expires = token.getExpiresAt();
        if (issued != null && expires != null && issued.isBefore(expires)
                && !issued.isAfter(Instant.now().plus(clockSkew))
                && Duration.between(issued, expires).compareTo(AccessTokenIssuer.LIFETIME) <= 0) {
            return OAuth2TokenValidatorResult.success();
        }
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid token lifetime", null));
    }

    private static boolean validTokenId(Object value) {
        if (!(value instanceof String id)) {
            return false;
        }
        try {
            return UUID.fromString(id).toString().equals(id);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
