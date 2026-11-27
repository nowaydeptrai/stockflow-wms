package com.nguyentandung.stockflow.wms.repository.inventory;

import com.nguyentandung.stockflow.wms.entity.inventory.StockMovement;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface StockMovementRepository extends Repository<StockMovement, Long> {

    Optional<StockMovement> findByPostingKey(String postingKey);
}
