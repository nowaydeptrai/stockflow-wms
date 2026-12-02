package com.nguyentandung.stockflow.wms.inventory.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import java.time.LocalDate;
import java.util.Objects;

public final class BatchRules {
    private BatchRules() {
    }

    public enum ExpiryRelation { NO_DATE, BEFORE_DATE, ON_DATE, AFTER_DATE }

    /** Compares expiry to a caller-provided business date. The comparison carries no allocation decision. */
    public static ExpiryRelation expiryRelation(LocalDate expiresOn, LocalDate businessDate) {
        Objects.requireNonNull(businessDate, "businessDate");
        if (expiresOn == null) {
            return ExpiryRelation.NO_DATE;
        }
        int comparison = expiresOn.compareTo(businessDate);
        if (comparison < 0) {
            return ExpiryRelation.BEFORE_DATE;
        }
        return comparison == 0 ? ExpiryRelation.ON_DATE : ExpiryRelation.AFTER_DATE;
    }

    public static boolean validNumber(String number) {
        return number != null && number.codePointCount(0, number.length()) <= 100
                && number.codePoints().anyMatch(point -> !Character.isWhitespace(point) && !Character.isSpaceChar(point))
                && number.codePoints().noneMatch(point -> Character.isISOControl(point)
                        || (point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE));
    }

    public static void validateForProduct(Product product, Batch batch) {
        if (product.isTrackBatch() != (batch != null)
                || (batch != null && !product.getId().equals(batch.getProduct().getId()))) {
            throw new BusinessException("Batch does not match product tracking or ownership");
        }
        if (batch != null) {
            validateDates(product, batch.getManufacturedOn(), batch.getExpiresOn());
        }
    }

    public static void validateDates(Product product, LocalDate manufacturedOn, LocalDate expiresOn) {
        if (expiresOn == null && product.isTrackExpiry()) {
            throw new BusinessException("Expiry date is required for this product");
        }
        if (manufacturedOn != null && expiresOn != null && expiresOn.isBefore(manufacturedOn)) {
            throw new BusinessException("Expiry date precedes manufacturing date");
        }
    }
}
