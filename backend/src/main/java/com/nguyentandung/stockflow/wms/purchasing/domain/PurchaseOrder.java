package com.nguyentandung.stockflow.wms.purchasing.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Supplier;
import com.nguyentandung.stockflow.wms.shared.persistence.BusinessDocument;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "purchase_orders")
public class PurchaseOrder extends BusinessDocument {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Setter
    @Column(name = "expected_delivery_on")
    private LocalDate expectedDeliveryOn;

    protected PurchaseOrder() {
    }

    public PurchaseOrder(String code, Supplier supplier) {
        setCode(code);
        this.supplier = supplier;
    }
}
