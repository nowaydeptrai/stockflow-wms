package com.nguyentandung.stockflow.wms.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;
import org.springframework.web.server.ResponseStatusException;

class CategoryServiceTests {
    @Test
    void normalizesCanonicalAsciiCode() {
        assertThat(CategoryService.normalizeCode("  i-02._z  ")).isEqualTo("I-02._Z");
        assertThat(CategoryService.normalizeCode("a".repeat(60))).hasSize(60);
        assertThatThrownBy(() -> CategoryService.normalizeCode("a".repeat(61)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"a b", "_a", "é01", "a/b", " "})
    void rejectsCodesOutsideTheApprovedAlphabet(String code) {
        assertThatThrownBy(() -> CategoryService.normalizeCode(code))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void escapesWildcardSearchAndTiesSortById() {
        assertThat(CategoryService.searchPattern("  A%_!  ")).isEqualTo("%a!%!_!!%");
        assertThat(CategoryService.sortBy("name,desc").toList()).containsExactly(
                Sort.Order.desc("name"), Sort.Order.asc("id"));
        assertThatThrownBy(() -> CategoryService.sortBy("parent.id,asc"))
                .isInstanceOf(ResponseStatusException.class);
    }
}
