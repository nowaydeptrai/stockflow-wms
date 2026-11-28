package com.nguyentandung.stockflow.wms.inventory.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.shared.persistence.AuditableEntity;
import com.nguyentandung.stockflow.wms.warehouse.domain.Location;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "stock_balances")
public class StockBalance extends AuditableEntity {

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
    @Column(name = "quantity_on_hand", nullable = false, precision = 20, scale = 6)
    private BigDecimal quantityOnHand = BigDecimal.ZERO;

    @Setter
    @Column(name = "quantity_reserved", nullable = false, precision = 20, scale = 6)
    private BigDecimal quantityReserved = BigDecimal.ZERO;

    @Setter
    @Column(name = "average_unit_cost", nullable = false, precision = 20, scale = 6)
    private BigDecimal averageUnitCost = BigDecimal.ZERO;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected StockBalance() {
    }

    public StockBalance(Warehouse warehouse, Location location, Product product) {
        this.warehouse = warehouse;
        this.location = location;
        this.product = product;
    }

    @Transient
    public BigDecimal getAvailableQuantity() {
        return quantityOnHand.subtract(quantityReserved);
    }
}
