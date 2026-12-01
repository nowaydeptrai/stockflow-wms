package com.nguyentandung.stockflow.wms.warehouse.application;

import static org.assertj.core.api.Assertions.*;

import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseModels.CreateWarehouse;
import org.junit.jupiter.api.Test;

class WarehouseModelsTests {
    @Test
    void normalizesWhitespaceAndRedactsAddressFromDiagnosticText() {
        var input = new CreateWarehouse("\u2003wh-001 ", " Main Warehouse ", " Line 1\nLine 2  ");
        assertThat(input.code()).isEqualTo("WH-001");
        assertThat(input.name()).isEqualTo("Main Warehouse");
        assertThat(input.address()).isEqualTo("Line 1\nLine 2");
        assertThat(input.toString()).doesNotContain("Line");
        assertThat(new CreateWarehouse("A", "Name", "  ").address()).isNull();
    }

    @Test
    void rejectsControlCharactersAndNonAsciiCaseExpansion() {
        assertThatThrownBy(() -> new CreateWarehouse("\u00DF001", "Name", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateWarehouse("WH-1", "Name\twith control", null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
