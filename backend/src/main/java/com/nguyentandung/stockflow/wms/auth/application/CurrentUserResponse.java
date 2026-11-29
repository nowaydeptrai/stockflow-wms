package com.nguyentandung.stockflow.wms.auth.application;

import java.util.List;

public record CurrentUserResponse(long id, String username, List<String> roles, List<String> permissions,
        WarehouseScope warehouseScope) {}
