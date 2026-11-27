package com.nguyentandung.stockflow.wms.entity.transfer;

import com.nguyentandung.stockflow.wms.entity.catalog.Product;
import com.nguyentandung.stockflow.wms.entity.inventory.Batch;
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
@Table(name = "stock_transfer_items")
public class StockTransferItem extends BaseEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_transfer_id", nullable = false)
    private StockTransfer stockTransfer;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_warehouse_id", nullable = false)
    private Warehouse sourceWarehouse;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destination_warehouse_id", nullable = false)
    private Warehouse destinationWarehouse;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_location_id", nullable = false)
    private Location sourceLocation;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destination_location_id", nullable = false)
    private Location destinationLocation;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id")
    private Batch batch;

    @Setter
    @Column(name = "quantity", nullable = false, precision = 20, scale = 6)
    private BigDecimal quantity;

    protected StockTransferItem() {
    }

    public StockTransferItem(
            StockTransfer stockTransfer,
            Warehouse sourceWarehouse,
            Warehouse destinationWarehouse,
            Location sourceLocation,
            Location destinationLocation,
            Product product,
            BigDecimal quantity) {
        this.stockTransfer = stockTransfer;
        this.sourceWarehouse = sourceWarehouse;
        this.destinationWarehouse = destinationWarehouse;
        this.sourceLocation = sourceLocation;
        this.destinationLocation = destinationLocation;
        this.product = product;
        this.quantity = quantity;
    }
}
