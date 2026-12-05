package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.UnitModels.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitConversionRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuantityConversionService {
    private static final int QUANTITY_SCALE = 6;
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("99999999999999.999999");
    private final UnitConversionRepository conversions;
    private final UnitCatalogSupport support;

    QuantityConversionService(UnitConversionRepository conversions, UnitCatalogSupport support) {
        this.conversions = conversions;
        this.support = support;
    }

    @PreAuthorize("hasAuthority('UNIT_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public QuantityView convert(long fromId, long toId, Long productId, BigDecimal quantity) {
        UnitCatalogSupport.requireProductAuthority(productId, "PRODUCT_READ");
        return resolveDocumentQuantity(fromId, toId, productId, quantity);
    }

    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public QuantityView resolveDocumentQuantity(long fromId, long toId, Long productId, BigDecimal quantity) {
        validateQuantity(quantity);
        var from = support.activeUnit(fromId);
        var product = productId == null ? null : support.activeProduct(productId);
        if (fromId == toId) {
            return new QuantityView(productId, fromId, toId, quantity, quantity.setScale(QUANTITY_SCALE),
                    null, null, null, BigDecimal.ONE, Direction.IDENTITY);
        }

        var to = support.activeUnit(toId);
        long low = Math.min(fromId, toId);
        long high = Math.max(fromId, toId);
        if (product != null) {
            support.validatePair(product, from, to);
        }
        var specific = product == null ? null : conversions.findPair(productId, low, high).orElse(null);
        var definition = specific == null ? conversions.findPair(null, low, high).orElse(null) : specific;
        if (definition == null || definition.getStatus() != ACTIVE) {
            throw new BusinessException(specific == null ? "Unsupported unit conversion"
                    : "Product-specific conversion is retired");
        }
        if (specific == null) {
            support.validatePair(null, from, to);
        }
        Direction direction = definition.getFromUnit().getId() == fromId ? Direction.DIRECT : Direction.RECIPROCAL;
        BigDecimal target = calculate(quantity, definition.getFactor(), direction);
        return new QuantityView(productId, fromId, toId, quantity, target, definition.getId(),
                definition.getVersion(), specific == null ? null : productId, definition.getFactor(), direction);
    }

    static void validateQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() < 0 || quantity.scale() > QUANTITY_SCALE
                || quantity.compareTo(MAX_QUANTITY) > 0) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Quantity must be a non-negative decimal within numeric(20,6)");
        }
    }

    static BigDecimal calculate(BigDecimal quantity, BigDecimal factor, Direction direction) {
        BigDecimal result = direction == Direction.DIRECT
                ? quantity.multiply(factor).setScale(QUANTITY_SCALE, RoundingMode.HALF_UP)
                : quantity.divide(factor, QUANTITY_SCALE, RoundingMode.HALF_UP);
        if (result.compareTo(MAX_QUANTITY) > 0 || (quantity.signum() != 0 && result.signum() == 0)) {
            throw new BusinessException("Converted quantity is outside the supported range");
        }
        return result;
    }
}
