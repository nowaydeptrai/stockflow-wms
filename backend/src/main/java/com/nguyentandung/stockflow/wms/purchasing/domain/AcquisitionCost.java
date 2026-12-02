package com.nguyentandung.stockflow.wms.purchasing.domain;

import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class AcquisitionCost {
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999999999.999999");

    private AcquisitionCost() {}

    public static BigDecimal perBaseUnit(BigDecimal price, BigDecimal factor, String direction) {
        BigDecimal cost = switch (direction) {
            case "DIRECT" -> price.divide(factor, 6, RoundingMode.HALF_UP);
            case "RECIPROCAL" -> price.multiply(factor).setScale(6, RoundingMode.HALF_UP);
            case "IDENTITY" -> price.setScale(6);
            default -> throw new BusinessException("Unsupported conversion direction");
        };
        if (cost.signum() <= 0 || cost.compareTo(MAX_AMOUNT) > 0) {
            throw new BusinessException("Derived acquisition cost is outside the supported range");
        }
        return cost;
    }
}
