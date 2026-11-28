package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findBySkuAndDeletedAtIsNull(String sku);
}
