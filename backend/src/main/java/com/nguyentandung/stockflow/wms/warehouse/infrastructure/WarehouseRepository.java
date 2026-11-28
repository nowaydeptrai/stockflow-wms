package com.nguyentandung.stockflow.wms.warehouse.infrastructure;

import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {

    Optional<Warehouse> findByCodeAndDeletedAtIsNull(String code);
}
