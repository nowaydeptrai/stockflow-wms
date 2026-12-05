package com.nguyentandung.stockflow.wms.issuing.application;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore.Allocation;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.math.BigDecimal;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class GoodsIssueCredential {
    private static final String PURPOSE = "goods-issue-preselection-v1";
    private static final JOSEObjectType TYPE = new JOSEObjectType(PURPOSE + "+jwt");
    private final KeyPair key;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    GoodsIssueCredential(KeyPair key) {
        this(key, Clock.systemUTC());
    }

    GoodsIssueCredential(KeyPair key, Clock clock) {
        this.key = key;
        this.clock = clock;
    }

    record Proof(UUID id, long recipient, SessionPrincipal issuer, long order, long warehouse,
                 long reservation, String binding, Instant expiresAt) {}

    GoodsIssueModels.Selection issue(SessionPrincipal issuer, long recipient, long order, Allocation row) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expires = now.plusSeconds(900);
        var claims = new JWTClaimsSet.Builder().issuer(PURPOSE).audience(PURPOSE)
                .subject(Long.toString(recipient)).jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now)).expirationTime(Date.from(expires))
                .claim("actor", issuer.userId()).claim("family", issuer.familyId().toString())
                .claim("securityVersion", issuer.securityVersion())
                .claim("order", order).claim("warehouse", row.warehouseId()).claim("reservation", row.id())
                .claim("binding", binding(row)).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(TYPE).build(), claims);
        try {
            jwt.sign(new RSASSASigner(key.getPrivate()));
        } catch (JOSEException e) {
            throw new IllegalStateException("Goods issue credential signing failed");
        }
        return new GoodsIssueModels.Selection(jwt.serialize(), expires, row.salesOrderLineId(), row.productId(),
                row.locationId(), row.batchId(), row.baseQuantity());
    }

    Proof read(String token, long recipient, long order, long warehouse) {
        if (token == null || token.isBlank()) {
            throw invalid();
        }
        try {
            var jwt = SignedJWT.parse(token);
            if (!TYPE.equals(jwt.getHeader().getType()) || !JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm())
                    || !jwt.verify(new RSASSAVerifier((RSAPublicKey) key.getPublic()))) {
                throw invalid();
            }
            var claims = jwt.getJWTClaimsSet();
            Instant issued = claims.getIssueTime().toInstant();
            Instant expires = claims.getExpirationTime().toInstant();
            Instant now = clock.instant();
            if (!PURPOSE.equals(claims.getIssuer()) || !claims.getAudience().equals(java.util.List.of(PURPOSE))
                    || !Long.toString(recipient).equals(claims.getSubject()) || claims.getLongClaim("order") != order
                    || claims.getLongClaim("warehouse") != warehouse || issued.isAfter(now) || !now.isBefore(expires)
                    || !issued.plusSeconds(900).equals(expires)) {
                throw invalid();
            }
            return new Proof(UUID.fromString(claims.getJWTID()), recipient,
                    new SessionPrincipal(claims.getLongClaim("actor"), UUID.fromString(claims.getStringClaim("family")),
                            claims.getLongClaim("securityVersion")), order, warehouse,
                    claims.getLongClaim("reservation"), claims.getStringClaim("binding"), expires);
        } catch (ParseException | JOSEException | IllegalArgumentException | NullPointerException e) {
            throw invalid();
        }
    }

    void check(Proof proof, Allocation row) {
        if (!clock.instant().isBefore(proof.expiresAt()) || !binding(row).equals(proof.binding())) {
            throw invalid();
        }
    }

    private static String binding(Allocation row) {
        BigDecimal quantity = row.baseQuantity().stripTrailingZeros();
        return row.salesOrderLineId() + ":" + row.balanceId() + ":" + row.productId() + ":"
                + row.locationId() + ":" + row.batchId() + ":" + quantity.toPlainString();
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Goods issue selection not found");
    }
}
