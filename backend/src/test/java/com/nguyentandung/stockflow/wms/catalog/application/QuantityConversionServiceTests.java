package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.UnitModels.Direction.*;
import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;

import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class QuantityConversionServiceTests {
    @Test
    void roundsOnlyAtTheQuantityBoundary() {
        assertThat(QuantityConversionService.calculate(new BigDecimal("1"), new BigDecimal("6"), RECIPROCAL))
                .isEqualTo(new BigDecimal("0.166667"));
        assertThat(QuantityConversionService.calculate(new BigDecimal("1.000001"),
                new BigDecimal("0.500000000000"), DIRECT)).isEqualTo(new BigDecimal("0.500001"));
    }

    @Test
    void rejectsOverflowAndNonzeroValuesThatRoundToZero() {
        assertThatThrownBy(() -> QuantityConversionService.calculate(
                new BigDecimal("99999999999999.999999"), BigDecimal.valueOf(2), DIRECT))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> QuantityConversionService.calculate(
                new BigDecimal("0.000001"), new BigDecimal("3"), RECIPROCAL))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void validatesInputDecimalAndUnitIdentifier() {
        QuantityConversionService.validateQuantity(BigDecimal.ZERO);
        assertThatThrownBy(() -> QuantityConversionService.validateQuantity(new BigDecimal("0.0000001")))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> QuantityConversionService.validateQuantity(BigDecimal.ONE.negate()))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(UnitCatalogSupport.normalizeCode(" kg-3 ")).isEqualTo("KG-3");
        assertThatThrownBy(() -> UnitCatalogSupport.normalizeCode("X".repeat(41)))
                .isInstanceOf(ResponseStatusException.class);
    }
}
