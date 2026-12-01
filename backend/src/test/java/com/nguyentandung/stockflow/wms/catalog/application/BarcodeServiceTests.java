package com.nguyentandung.stockflow.wms.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class BarcodeServiceTests {
    @Test
    void normalizesOnlySurroundingWhitespaceAndCountsUnicodeCharacters() {
        assertThat(BarcodeService.normalize("\u200300001a /+% B ")).isEqualTo("00001a /+% B");
        String code = "\uD83D\uDCE6".repeat(128);
        assertThat(BarcodeService.normalize(code)).isEqualTo(code);
        assertThatThrownBy(() -> BarcodeService.normalize(code + "X")).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void rejectsNullBlankControlsAndUnpairedSurrogates() {
        for (String invalid : new String[] {null, " \u2003 ", "\t001", "00\u00851", "\uD800"}) {
            assertThatThrownBy(() -> BarcodeService.normalize(invalid)).isInstanceOf(ResponseStatusException.class);
        }
    }
}
