package com.nguyentandung.stockflow.wms.repository.inventory;

import com.nguyentandung.stockflow.wms.entity.inventory.StockBalance;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockBalanceRepository extends JpaRepository<StockBalance, Long> {

    Optional<StockBalance> findByWarehouse_IdAndLocation_IdAndProduct_IdAndBatch_Id(
            long warehouseId, long locationId, long productId, Long batchId);
}
