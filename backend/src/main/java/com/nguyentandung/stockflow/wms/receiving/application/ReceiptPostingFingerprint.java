package com.nguyentandung.stockflow.wms.receiving.application;

import com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ReceiptPostingFingerprint {
    public static final int VERSION = 1;
    private static final JsonMapper CANONICAL_JSON = JsonMapper.builder().build();

    public byte[] request(int version, long receipt, long admittedVersion, UUID operation) {
        if (version != VERSION) {
            throw new IllegalArgumentException("Unsupported posting fingerprint version");
        }
        return digest(List.of("stockflow.goods-receipt.post", version, id(receipt), id(admittedVersion),
                operation.toString()));
    }

    public byte[] context(GoodsReceiptModels.Header receipt, List<GoodsReceiptModels.Line> lines,
                          Map<Long, PurchaseOrderModels.Line> source) {
        var material = lines.stream().sorted(Comparator.comparingLong(GoodsReceiptModels.Line::id)).map(line -> {
            var snapshot = line.conversion();
            var orderLine = source.get(line.purchaseOrderLineId());
            return Arrays.asList(id(line.id()), id(line.purchaseOrderLineId()), id(line.productId()),
                    id(line.locationId()), id(line.batchId()), id(snapshot.enteredUnitId()), id(snapshot.baseUnitId()),
                    decimal(snapshot.enteredQuantity(), 6), decimal(snapshot.baseQuantity(), 6),
                    id(snapshot.conversionId()), id(snapshot.conversionVersion()), decimal(snapshot.factor(), 12),
                    snapshot.direction(), decimal(orderLine.baseQuantity(), 6), id(orderLine.orderUnitId()),
                    decimal(orderLine.unitPrice(), 6), decimal(orderLine.conversionFactor(), 12),
                    orderLine.conversionDirection(), decimal(line.baseUnitCost(), 6));
        }).toList();
        return digest(List.of("stockflow.goods-receipt.context", VERSION, id(receipt.id()),
                id(receipt.purchaseOrderId()), id(receipt.warehouseId()), id(receipt.supplierId()),
                receipt.currency(), material));
    }

    private byte[] digest(List<?> value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(CANONICAL_JSON.writeValueAsBytes(value));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }

    private static String id(Long number) {
        return number == null ? null : number.toString();
    }

    private static String decimal(BigDecimal number, int scale) {
        return number.setScale(scale, RoundingMode.UNNECESSARY).toPlainString();
    }
}
