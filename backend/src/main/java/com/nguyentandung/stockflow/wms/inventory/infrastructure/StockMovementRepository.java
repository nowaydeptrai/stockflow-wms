package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import com.nguyentandung.stockflow.wms.inventory.domain.StockMovement;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface StockMovementRepository extends Repository<StockMovement, Long> {

    Optional<StockMovement> findByPostingKey(String postingKey);
}
