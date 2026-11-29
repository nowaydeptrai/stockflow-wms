package com.nguyentandung.stockflow.wms.auth.application;

import java.util.List;

public record AuthorizationGrants(List<String> roles, List<String> permissions) {
    public static final String GLOBAL_WAREHOUSE_ACCESS = "WAREHOUSE_ACCESS_GLOBAL";

    public AuthorizationGrants {
        roles = List.copyOf(roles);
        permissions = List.copyOf(permissions);
    }

    boolean hasGlobalWarehouseAccess() {
        return permissions.contains(GLOBAL_WAREHOUSE_ACCESS);
    }
}
