package com.nguyentandung.stockflow.wms.catalog.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.SoftDeletableEntity;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "products")
public class Product extends SoftDeletableEntity {

    @Column(name = "sku", nullable = false, length = 80, updatable = false)
    private String sku;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Setter
    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "base_unit_id", nullable = false)
    private Unit baseUnit;

    @Setter
    @Column(name = "track_batch", nullable = false)
    private boolean trackBatch;

    @Setter
    @Column(name = "track_expiry", nullable = false)
    private boolean trackExpiry;

    @Setter
    @Column(name = "min_stock", nullable = false, precision = 20, scale = 6)
    private BigDecimal minStock = BigDecimal.ZERO;

    @Setter
    @Column(name = "max_stock", precision = 20, scale = 6)
    private BigDecimal maxStock;

    @Setter
    @Column(name = "cost_price", nullable = false, precision = 20, scale = 6)
    private BigDecimal costPrice = BigDecimal.ZERO;

    @Setter
    @Column(name = "sale_price", nullable = false, precision = 20, scale = 6)
    private BigDecimal salePrice = BigDecimal.ZERO;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private MasterStatus status = MasterStatus.ACTIVE;

    protected Product() {
    }

    public Product(String sku, String name, Unit baseUnit) {
        this.sku = sku;
        this.name = name;
        this.baseUnit = baseUnit;
    }
}
