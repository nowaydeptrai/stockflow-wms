package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import com.nguyentandung.stockflow.wms.catalog.domain.ProductBarcode;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductBarcodeRepository extends JpaRepository<ProductBarcode, Long> {

    Optional<ProductBarcode> findByBarcodeAndProduct_DeletedAtIsNull(String barcode);
}
