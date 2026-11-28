package com.nguyentandung.stockflow.wms.receiving.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.inventory.domain.Batch;
import com.nguyentandung.stockflow.wms.purchasing.domain.PurchaseOrder;
import com.nguyentandung.stockflow.wms.purchasing.domain.PurchaseOrderItem;
import com.nguyentandung.stockflow.wms.shared.persistence.BaseEntity;
import com.nguyentandung.stockflow.wms.warehouse.domain.Location;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "goods_receipt_items")
public class GoodsReceiptItem extends BaseEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "goods_receipt_id", nullable = false)
    private GoodsReceipt goodsReceipt;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id")
    private Batch batch;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false)
    private Location location;

    @Setter
    @Column(name = "quantity", nullable = false, precision = 20, scale = 6)
    private BigDecimal quantity;

    @Setter
    @Column(name = "unit_cost", nullable = false, precision = 20, scale = 6)
    private BigDecimal unitCost;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_id")
    private PurchaseOrder purchaseOrder;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_item_id")
    private PurchaseOrderItem purchaseOrderItem;

    protected GoodsReceiptItem() {
    }

    public GoodsReceiptItem(
            GoodsReceipt goodsReceipt,
            Warehouse warehouse,
            Product product,
            Location location,
            BigDecimal quantity,
            BigDecimal unitCost) {
        this.goodsReceipt = goodsReceipt;
        this.warehouse = warehouse;
        this.product = product;
        this.location = location;
        this.quantity = quantity;
        this.unitCost = unitCost;
    }
}
