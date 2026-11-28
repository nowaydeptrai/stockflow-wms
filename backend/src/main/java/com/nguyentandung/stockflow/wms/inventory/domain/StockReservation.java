package com.nguyentandung.stockflow.wms.inventory.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.sales.domain.SalesOrderItem;
import com.nguyentandung.stockflow.wms.shared.persistence.AuditableEntity;
import com.nguyentandung.stockflow.wms.inventory.domain.ReservationStatus;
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
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "stock_reservations")
public class StockReservation extends AuditableEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_balance_id", nullable = false)
    private StockBalance stockBalance;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_item_id", nullable = false)
    private SalesOrderItem salesOrderItem;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Setter
    @Column(name = "quantity", nullable = false, precision = 20, scale = 6)
    private BigDecimal quantity;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ReservationStatus status = ReservationStatus.ACTIVE;

    @Setter
    @Column(name = "expires_at")
    private Instant expiresAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected StockReservation() {
    }

    public StockReservation(StockBalance stockBalance, SalesOrderItem salesOrderItem, Product product, BigDecimal quantity) {
        this.stockBalance = stockBalance;
        this.salesOrderItem = salesOrderItem;
        this.product = product;
        this.quantity = quantity;
    }
}
