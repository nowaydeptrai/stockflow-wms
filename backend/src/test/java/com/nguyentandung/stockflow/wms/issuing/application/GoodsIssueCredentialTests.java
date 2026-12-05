package com.nguyentandung.stockflow.wms.issuing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore.Allocation;
import java.math.BigDecimal;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GoodsIssueCredentialTests {
    @Test
    void credentialExpiresAtFifteenMinutesAndBindsSubjectOrderWarehouseAndSelection() throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA");
        keys.initialize(2048);
        var key = keys.generateKeyPair();
        var start = Instant.parse("2026-12-05T00:00:00Z");
        var service = new GoodsIssueCredential(key, Clock.fixed(start, ZoneOffset.UTC));
        var row = new Allocation(1, 2, 3, 4, 5, 6, null, BigDecimal.TEN, "ACTIVE");
        var issuer = new SessionPrincipal(7, UUID.randomUUID(), 0);
        var response = service.issue(issuer, 8, 9, row);
        var proof = service.read(response.credential(), 8, 9, 4);
        service.check(proof, row);
        assertThat(proof.expiresAt()).isEqualTo(start.plusSeconds(900));
        assertThatThrownBy(() -> service.read(response.credential(), 10, 9, 4)).hasMessageContaining("404");
        assertThatThrownBy(() -> service.read(response.credential(), 8, 10, 4)).hasMessageContaining("404");
        assertThatThrownBy(() -> service.read(response.credential(), 8, 9, 10)).hasMessageContaining("404");
        assertThatThrownBy(() -> service.check(proof,
                new Allocation(1, 2, 3, 4, 5, 6, null, BigDecimal.ONE, "ACTIVE"))).hasMessageContaining("404");
        var expired = new GoodsIssueCredential(key, Clock.fixed(start.plusSeconds(900), ZoneOffset.UTC));
        assertThatThrownBy(() -> expired.read(response.credential(), 8, 9, 4)).hasMessageContaining("404");
    }
}
