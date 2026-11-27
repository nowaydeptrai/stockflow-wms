package com.nguyentandung.stockflow.wms.repository.catalog;

import com.nguyentandung.stockflow.wms.entity.catalog.Product;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findBySkuAndDeletedAtIsNull(String sku);
}
