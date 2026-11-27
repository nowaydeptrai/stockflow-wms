package com.nguyentandung.stockflow.wms.repository.purchasing;

import com.nguyentandung.stockflow.wms.entity.purchasing.PurchaseOrder;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    Optional<PurchaseOrder> findByCode(String code);
}
