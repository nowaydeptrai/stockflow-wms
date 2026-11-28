package com.nguyentandung.stockflow.wms.purchasing.infrastructure;

import com.nguyentandung.stockflow.wms.purchasing.domain.PurchaseOrder;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    Optional<PurchaseOrder> findByCode(String code);
}
