package com.nguyentandung.stockflow.wms.catalog.application;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;

import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class ProductServiceTests {
    @Test
    void canonicalizesOnlyApprovedSkuCharacters() {
        assertThat(ProductService.normalizeSku(" sf-i.02 ")).isEqualTo("SF-I.02");
        assertThat(ProductService.normalizeSku("a".repeat(80))).hasSize(80);
        assertThatThrownBy(() -> ProductService.normalizeSku("a".repeat(81))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> ProductService.normalizeSku("invalid/sku")).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void validatesThresholdOrderAndTrackingPolicy() {
        ProductService.validatePolicy(true, true, new BigDecimal("2"), new BigDecimal("2.000000"));
        assertThatThrownBy(() -> ProductService.validatePolicy(false, true, BigDecimal.ZERO, null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ProductService.validatePolicy(false, false, BigDecimal.ONE, BigDecimal.ZERO))
                .isInstanceOf(BusinessException.class);
    }
}
