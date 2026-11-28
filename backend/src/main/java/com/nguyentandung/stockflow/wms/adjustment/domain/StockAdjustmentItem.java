package com.nguyentandung.stockflow.wms.adjustment.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.inventory.domain.Batch;
import com.nguyentandung.stockflow.wms.shared.persistence.BaseEntity;
import com.nguyentandung.stockflow.wms.warehouse.domain.Location;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "stock_adjustment_items")
public class StockAdjustmentItem extends BaseEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_adjustment_id", nullable = false)
    private StockAdjustment stockAdjustment;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false)
    private Location location;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id")
    private Batch batch;

    @Setter
    @Column(name = "system_quantity", nullable = false, precision = 20, scale = 6)
    private BigDecimal systemQuantity;

    @Setter
    @Column(name = "counted_quantity", nullable = false, precision = 20, scale = 6)
    private BigDecimal countedQuantity;

    protected StockAdjustmentItem() {
    }

    public StockAdjustmentItem(
            StockAdjustment stockAdjustment,
            Warehouse warehouse,
            Location location,
            Product product,
            BigDecimal systemQuantity,
            BigDecimal countedQuantity) {
        this.stockAdjustment = stockAdjustment;
        this.warehouse = warehouse;
        this.location = location;
        this.product = product;
        this.systemQuantity = systemQuantity;
        this.countedQuantity = countedQuantity;
    }

    @Transient
    public BigDecimal getQuantityDifference() {
        return countedQuantity.subtract(systemQuantity);
    }
}
