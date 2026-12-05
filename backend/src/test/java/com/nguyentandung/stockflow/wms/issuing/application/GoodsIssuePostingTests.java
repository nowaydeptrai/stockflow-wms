package com.nguyentandung.stockflow.wms.issuing.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GoodsIssuePostingTests {
    @Test
    void approvedFingerprintAndV27IdentityMatchIndependentVectors() {
        assertThat(HexFormat.of().formatHex(GoodsIssuePosting.fingerprint(17, 42, 2)))
                .isEqualTo("8ca49cf8c49f9c085f8b2421786f06c1972727ed881d2fa08dae211a98532ba4");
        UUID key = UUID.fromString("12345678-1234-5678-9876-123456789abc");
        UUID derived = GoodsIssuePosting.consumptionKey(key, 42);
        assertThat(derived.toString()).isEqualTo("b79a5de9-834d-5a99-b410-7bc1d6a700a2");
        assertThat(GoodsIssuePosting.consumptionKey(key, 43)).isNotEqualTo(derived);
    }
}
