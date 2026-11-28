package com.nguyentandung.stockflow.wms.receiving.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Supplier;
import com.nguyentandung.stockflow.wms.purchasing.domain.PurchaseOrder;
import com.nguyentandung.stockflow.wms.shared.persistence.BusinessDocument;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "goods_receipts")
public class GoodsReceipt extends BusinessDocument {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_id")
    private PurchaseOrder purchaseOrder;

    @Setter
    @Column(name = "received_at")
    private Instant receivedAt;

    protected GoodsReceipt() {
    }

    public GoodsReceipt(String code, Warehouse warehouse, Supplier supplier) {
        setCode(code);
        this.warehouse = warehouse;
        this.supplier = supplier;
    }
}
