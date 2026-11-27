package com.nguyentandung.stockflow.wms.repository.warehouse;

import com.nguyentandung.stockflow.wms.entity.warehouse.Location;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocationRepository extends JpaRepository<Location, Long> {

    Optional<Location> findByWarehouse_IdAndCodeAndDeletedAtIsNullAndWarehouse_DeletedAtIsNull(long warehouseId, String code);
}
