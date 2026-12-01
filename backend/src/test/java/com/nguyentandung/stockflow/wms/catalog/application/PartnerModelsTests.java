package com.nguyentandung.stockflow.wms.catalog.application;

import static org.assertj.core.api.Assertions.*;

import com.nguyentandung.stockflow.wms.catalog.application.PartnerModels.CreatePartner;
import org.junit.jupiter.api.Test;

class PartnerModelsTests {
    @Test
    void normalizesIdentityAndOptionalContactFields() {
        var request = new CreatePartner("  ab-001 ", " Partner ", " ", " 0900123 ", " line 1\nline 2 ");
        assertThat(request.code()).isEqualTo("AB-001");
        assertThat(request.name()).isEqualTo("Partner");
        assertThat(request.email()).isNull();
        assertThat(request.phone()).isEqualTo("0900123");
        assertThat(request.address()).isEqualTo("line 1\nline 2");
        assertThat(request.toString()).doesNotContain("0900123", "line 1");
    }

    @Test
    void rejectsUnicodeCodeExpansionsAndUnsupportedControls() {
        assertThatThrownBy(() -> new CreatePartner("\u00DF001", "Partner", null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PartnerModels.clean("090\t123", false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PartnerModels.clean("address\u0000", true)).isInstanceOf(IllegalArgumentException.class);
    }
}
