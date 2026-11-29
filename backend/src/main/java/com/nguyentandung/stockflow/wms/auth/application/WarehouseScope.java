package com.nguyentandung.stockflow.wms.auth.application;

import java.util.List;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

public record WarehouseScope(boolean globalAccess, List<Long> warehouseIds) {
    public WarehouseScope {
        warehouseIds = List.copyOf(warehouseIds);
    }

    public Predicate restrict(Path<Long> warehouseId, CriteriaBuilder criteria) {
        return warehouseIds.isEmpty() ? criteria.disjunction() : warehouseId.in(warehouseIds);
    }
}
