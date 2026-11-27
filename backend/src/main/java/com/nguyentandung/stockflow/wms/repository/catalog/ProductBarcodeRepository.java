package com.nguyentandung.stockflow.wms.repository.catalog;

import com.nguyentandung.stockflow.wms.entity.catalog.ProductBarcode;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductBarcodeRepository extends JpaRepository<ProductBarcode, Long> {

    Optional<ProductBarcode> findByBarcodeAndProduct_DeletedAtIsNull(String barcode);
}
