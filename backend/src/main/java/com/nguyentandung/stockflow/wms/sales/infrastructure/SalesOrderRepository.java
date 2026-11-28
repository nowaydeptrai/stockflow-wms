package com.nguyentandung.stockflow.wms.sales.infrastructure;

import com.nguyentandung.stockflow.wms.sales.domain.SalesOrder;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    Optional<SalesOrder> findByCode(String code);
}
