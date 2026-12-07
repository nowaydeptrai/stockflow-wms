package com.nguyentandung.stockflow.wms.inventory.domain;

import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MovingAverage {
    private MovingAverage() {
    }

    public record Change(BigDecimal quantity, BigDecimal value, BigDecimal delta, BigDecimal ledgerCost) {}

    public static Change receipt(BigDecimal quantity, BigDecimal value, BigDecimal incoming, BigDecimal cost) {
        if (cost == null || cost.signum() <= 0) {
            throw new BusinessException("Receipt cost must be positive per base unit");
        }
        requireRange(cost, 20, 6);
        BigDecimal delta = incoming.multiply(cost).setScale(12);
        return checked(quantity.add(incoming), value.add(delta), delta, cost);
    }

    public static Change issue(BigDecimal quantity, BigDecimal value, BigDecimal outgoing) {
        if (quantity.signum() <= 0 || outgoing.compareTo(quantity) > 0) {
            throw new BusinessException("Insufficient valued stock");
        }
        BigDecimal delta = outgoing.compareTo(quantity) == 0 ? value
                : value.multiply(outgoing).divide(quantity, 12, RoundingMode.HALF_UP);
        return checked(quantity.subtract(outgoing), value.subtract(delta), delta.negate(), average(quantity, value));
    }

    public static Change transferCredit(BigDecimal quantity, BigDecimal value, BigDecimal incoming, BigDecimal carried) {
        return checked(quantity.add(incoming), value.add(carried), carried, average(incoming, carried));
    }

    public static BigDecimal average(BigDecimal quantity, BigDecimal value) {
        return quantity.signum() == 0 ? BigDecimal.ZERO.setScale(6)
                : value.divide(quantity, 6, RoundingMode.HALF_UP);
    }

    public static void requireRange(BigDecimal value, int precision, int scale) {
        if (value.scale() > scale || (long) value.precision() - value.scale() > precision - scale) {
            throw new BusinessException("Inventory numeric value exceeds supported precision");
        }
    }

    private static Change checked(BigDecimal quantity, BigDecimal value, BigDecimal delta, BigDecimal cost) {
        requireRange(quantity, 26, 6);
        requireRange(value, 40, 12);
        requireRange(cost, 20, 6);
        return new Change(quantity, value, delta, cost);
    }
}
