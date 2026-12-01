package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.*;

import com.nguyentandung.stockflow.wms.catalog.application.PartnerModels.PartnerView;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.PageRequest;

final class PartnerSupport {
    private static final Map<String, String> SORT_FIELDS = Map.of("id", "id", "code", "code", "name", "name");

    private PartnerSupport() {}

    static PageRequest page(int page, int size, String order) {
        return PageRequest.of(page, size, sort(order, SORT_FIELDS));
    }

    static java.util.List<String> changedFields(PartnerView before, PartnerModels.UpdatePartner after) {
        var fields = new ArrayList<String>();
        if (!before.name().equals(after.name())) {
            fields.add("name");
        }
        if (!Objects.equals(before.email(), after.email())) {
            fields.add("email");
        }
        if (!Objects.equals(before.phone(), after.phone())) {
            fields.add("phone");
        }
        if (!Objects.equals(before.address(), after.address())) {
            fields.add("address");
        }
        return fields;
    }

    static Map<String, Object> snapshot(PartnerView partner) {
        return Map.of("code", partner.code(), "name", partner.name(), "status", partner.status().name(),
                "version", partner.version(), "hasEmail", partner.email() != null,
                "hasPhone", partner.phone() != null, "hasAddress", partner.address() != null);
    }
}
