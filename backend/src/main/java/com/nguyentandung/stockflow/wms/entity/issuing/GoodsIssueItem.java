package com.nguyentandung.stockflow.wms.entity.issuing;

import com.nguyentandung.stockflow.wms.entity.catalog.Product;
import com.nguyentandung.stockflow.wms.entity.inventory.Batch;
import com.nguyentandung.stockflow.wms.entity.sales.SalesOrder;
import com.nguyentandung.stockflow.wms.entity.sales.SalesOrderItem;
import com.nguyentandung.stockflow.wms.entity.shared.BaseEntity;
import com.nguyentandung.stockflow.wms.entity.warehouse.Location;
import com.nguyentandung.stockflow.wms.entity.warehouse.Warehouse;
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
@Table(name = "goods_issue_items")
public class GoodsIssueItem extends BaseEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "goods_issue_id", nullable = false)
    private GoodsIssue goodsIssue;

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
    @JoinColumn(name = "sales_order_id")
    private SalesOrder salesOrder;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_order_item_id")
    private SalesOrderItem salesOrderItem;

    protected GoodsIssueItem() {
    }

    public GoodsIssueItem(
            GoodsIssue goodsIssue,
            Warehouse warehouse,
            Product product,
            Location location,
            BigDecimal quantity,
            BigDecimal unitCost) {
        this.goodsIssue = goodsIssue;
        this.warehouse = warehouse;
        this.product = product;
        this.location = location;
        this.quantity = quantity;
        this.unitCost = unitCost;
    }
}
