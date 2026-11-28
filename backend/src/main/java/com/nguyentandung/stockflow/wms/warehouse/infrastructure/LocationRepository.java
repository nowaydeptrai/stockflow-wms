package com.nguyentandung.stockflow.wms.warehouse.infrastructure;

import com.nguyentandung.stockflow.wms.warehouse.domain.Location;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocationRepository extends JpaRepository<Location, Long> {

    Optional<Location> findByWarehouse_IdAndCodeAndDeletedAtIsNullAndWarehouse_DeletedAtIsNull(long warehouseId, String code);
}
