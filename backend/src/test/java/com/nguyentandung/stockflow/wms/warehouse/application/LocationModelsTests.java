package com.nguyentandung.stockflow.wms.warehouse.application;

import static org.assertj.core.api.Assertions.*;

import com.nguyentandung.stockflow.wms.warehouse.application.LocationModels.CreateLocation;
import org.junit.jupiter.api.Test;

class LocationModelsTests {
    @Test
    void sharesCanonicalCodeRulesAndTrimsName() {
        var request = new CreateLocation(" \u2003a-01._ ", " Main location ");
        assertThat(request.code()).isEqualTo("A-01._");
        assertThat(request.name()).isEqualTo("Main location");
    }

    @Test
    void rejectsUnicodeCaseExpansionAndControls() {
        assertThatThrownBy(() -> new CreateLocation("\u00DF", "Location")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreateLocation("A", "Line\tTab")).isInstanceOf(IllegalArgumentException.class);
    }
}
