package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import com.nguyentandung.stockflow.wms.catalog.domain.ProductBarcode;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductBarcodeRepository extends JpaRepository<ProductBarcode, Long> {

    Page<ProductBarcode> findByProduct_Id(long productId, Pageable pageable);

    Optional<ProductBarcode> findByIdAndProduct_Id(long id, long productId);

    @EntityGraph(attributePaths = {"product", "product.baseUnit"})
    Optional<ProductBarcode> findByBarcodeAndStatusAndProduct_StatusAndProduct_DeletedAtIsNull(
            String barcode, MasterStatus status, MasterStatus productStatus);
}
