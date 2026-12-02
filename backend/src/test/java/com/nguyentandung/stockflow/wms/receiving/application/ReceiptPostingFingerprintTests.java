package com.nguyentandung.stockflow.wms.receiving.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class ReceiptPostingFingerprintTests {
    private final ReceiptPostingFingerprint fingerprints = new ReceiptPostingFingerprint();
    private final UUID uuid = UUID.fromString("12345678-abcd-4321-aaaa-123456789abc");

    @Test
    void requestGoldenBytesAndStrictInput() throws Exception {
        var normalized = ReceiptPostingModels.Request.parse(List.of(uuid.toString().toUpperCase(java.util.Locale.ROOT)),
                " { \"version\" : 2 } ");
        assertThat(fingerprints.request(1, 9, normalized.version(), normalized.operationId()))
                .isEqualTo(hash("[\"stockflow.goods-receipt.post\",1,\"9\",\"2\",\"12345678-abcd-4321-aaaa-123456789abc\"]"));
        assertThat(fingerprints.request(1, 9, 3, uuid)).isNotEqualTo(fingerprints.request(1, 9, 2, uuid));
        assertThatThrownBy(() -> ReceiptPostingModels.Request.parse(List.of(uuid.toString(), uuid.toString()), "{\"version\":2}"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> ReceiptPostingModels.Request.parse(List.of(uuid.toString()), "{\"version\":2,\"version\":2}"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void contextGoldenBytesSortLineIdsAndNormalizeDecimalsAndNulls() throws Exception {
        var header = new GoodsReceiptModels.Header(9, "PN", DocumentStatus.CONFIRMED, 7, 8, 1,
                null, null, 2, null, null, "VND");
        var order = new PurchaseOrderModels.Line(2, 3, 4, 4, new BigDecimal("2"), new BigDecimal("2.0"),
                null, null, BigDecimal.ONE, "IDENTITY", new BigDecimal("120.000000"));
        var line = line(5, "1.000");
        var later = line(6, "1");
        String a = "[\"5\",\"2\",\"3\",\"6\",null,\"4\",\"4\",\"1.000000\",\"1.000000\",null,null,"
                + "\"1.000000000000\",\"IDENTITY\",\"2.000000\",\"4\",\"120.000000\",\"1.000000000000\","
                + "\"IDENTITY\",\"120.000000\"]";
        String b = "[\"6" + a.substring(3);
        var expected = hash("[\"stockflow.goods-receipt.context\",1,\"9\",\"1\",\"7\",\"8\",\"VND\",[" + a + "," + b + "]]");
        assertThat(fingerprints.context(header, List.of(later, line), Map.of(2L, order))).isEqualTo(expected);
        assertThat(fingerprints.context(header, List.of(line(5, "1"), later), Map.of(2L, order))).isEqualTo(expected);
        assertThat(fingerprints.context(header, List.of(line(5, "2"), later), Map.of(2L, order))).isNotEqualTo(expected);
    }

    private static GoodsReceiptModels.Line line(long id, String quantity) {
        var amount = new BigDecimal(quantity);
        return new GoodsReceiptModels.Line(id, 2, 3, 6, null, new GoodsReceiptModels.Snapshot(
                4, 4, amount, amount, null, null, BigDecimal.ONE, "IDENTITY"), new BigDecimal("120"), false);
    }

    private static byte[] hash(String value) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    }
}
