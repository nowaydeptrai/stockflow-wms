package com.nguyentandung.stockflow.wms.catalog.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.AuditableEntity;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "product_barcodes")
public class ProductBarcode extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "barcode", nullable = false, length = 128, updatable = false)
    private String barcode;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MasterStatus status = MasterStatus.ACTIVE;

    @Version
    @Column(nullable = false)
    private long version;

    protected ProductBarcode() {
    }

    public ProductBarcode(Product product, String barcode) {
        this.product = product;
        this.barcode = barcode;
    }
}
