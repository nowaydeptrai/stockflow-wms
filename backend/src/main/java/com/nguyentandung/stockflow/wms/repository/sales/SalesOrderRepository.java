package com.nguyentandung.stockflow.wms.repository.sales;

import com.nguyentandung.stockflow.wms.entity.sales.SalesOrder;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    Optional<SalesOrder> findByCode(String code);
}
