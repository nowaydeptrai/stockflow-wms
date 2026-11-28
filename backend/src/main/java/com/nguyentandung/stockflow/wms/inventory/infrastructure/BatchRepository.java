package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import com.nguyentandung.stockflow.wms.inventory.domain.Batch;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BatchRepository extends JpaRepository<Batch, Long> {

    Optional<Batch> findByProduct_IdAndBatchNumber(long productId, String batchNumber);
}
