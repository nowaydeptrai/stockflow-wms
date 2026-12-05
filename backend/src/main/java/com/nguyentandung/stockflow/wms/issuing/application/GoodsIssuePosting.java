package com.nguyentandung.stockflow.wms.issuing.application;

import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.UUID;

public final class GoodsIssuePosting {
    private static final UUID DNS = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");

    private GoodsIssuePosting() {}

    public record Movement(long issueLineId, long salesOrderLineId, long movementId, BigDecimal signedBaseQuantity) {}
    public record Quantity(long salesOrderLineId, BigDecimal orderedBaseQuantity, BigDecimal issuedBaseQuantity,
                           BigDecimal outstandingBaseQuantity) {}
    public record Result(UUID operationId, long goodsIssueId, DocumentStatus goodsIssueStatus, long goodsIssueVersion,
                         long salesOrderId, DocumentStatus salesOrderStatus, long salesOrderVersion,
                         List<Movement> movements, List<Quantity> fulfillment) {}

    static byte[] fingerprint(long warehouse, long issue, long version) {
        return digest("SHA-256").digest(("stockflow.goods-issue.post.v1\n" + warehouse + "\n" + issue + "\n" + version)
                .getBytes(StandardCharsets.UTF_8));
    }

    static UUID consumptionKey(UUID operation, long line) {
        var hash = digest("SHA-1");
        hash.update(ByteBuffer.allocate(16).putLong(DNS.getMostSignificantBits())
                .putLong(DNS.getLeastSignificantBits()).array());
        byte[] bytes = hash.digest(("stockflow-wms.goods-issue-post.v1/" + operation + "/" + line)
                .getBytes(StandardCharsets.UTF_8));
        bytes[6] = (byte) ((bytes[6] & 0x0f) | 0x50);
        bytes[8] = (byte) ((bytes[8] & 0x3f) | 0x80);
        var buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static MessageDigest digest(String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(algorithm + " unavailable", error);
        }
    }
}
