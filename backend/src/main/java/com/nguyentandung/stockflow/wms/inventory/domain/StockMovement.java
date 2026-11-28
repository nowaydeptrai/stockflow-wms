package com.nguyentandung.stockflow.wms.inventory.domain;

import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.shared.persistence.CreatedEntity;
import com.nguyentandung.stockflow.wms.warehouse.domain.Location;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentType;
import com.nguyentandung.stockflow.wms.inventory.domain.MovementType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

@Getter
@Entity
@Table(name = "stock_movements")
@Immutable
public class StockMovement extends CreatedEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 32, updatable = false)
    private MovementType movementType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false, updatable = false)
    private Warehouse warehouse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false, updatable = false)
    private Location location;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id", updatable = false)
    private Batch batch;

    @Column(name = "quantity", nullable = false, precision = 20, scale = 6, updatable = false)
    private BigDecimal quantity;

    @Column(name = "unit_cost", nullable = false, precision = 20, scale = 6, updatable = false)
    private BigDecimal unitCost;

    @Enumerated(EnumType.STRING)
    @Column(name = "ref_type", nullable = false, length = 32, updatable = false)
    private DocumentType refType;

    @Column(name = "ref_id", nullable = false, updatable = false)
    private long refId;

    @Column(name = "ref_line_id", nullable = false, updatable = false)
    private long refLineId;

    @Column(name = "posting_key", nullable = false, length = 160, updatable = false)
    private String postingKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    protected StockMovement() {
    }

    public StockMovement(
            MovementType movementType,
            Product product,
            Warehouse warehouse,
            Location location,
            Batch batch,
            BigDecimal quantity,
            BigDecimal unitCost,
            DocumentType refType,
            long refId,
            long refLineId,
            String postingKey,
            User createdBy) {
        this.movementType = movementType;
        this.product = product;
        this.warehouse = warehouse;
        this.location = location;
        this.batch = batch;
        this.quantity = quantity;
        this.unitCost = unitCost;
        this.refType = refType;
        this.refId = refId;
        this.refLineId = refLineId;
        this.postingKey = postingKey;
        this.createdBy = createdBy;
    }
}
