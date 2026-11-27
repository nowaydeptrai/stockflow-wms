package com.nguyentandung.stockflow.wms.repository.warehouse;

import com.nguyentandung.stockflow.wms.entity.warehouse.Warehouse;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {

    Optional<Warehouse> findByCodeAndDeletedAtIsNull(String code);
}
