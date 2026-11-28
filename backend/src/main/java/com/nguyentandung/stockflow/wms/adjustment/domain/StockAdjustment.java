package com.nguyentandung.stockflow.wms.adjustment.domain;

import com.nguyentandung.stockflow.wms.auth.domain.User;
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
@Table(name = "stock_adjustments")
public class StockAdjustment extends BusinessDocument {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Setter
    @Column(name = "reason", nullable = false, columnDefinition = "text")
    private String reason;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by")
    private User approvedBy;

    @Setter
    @Column(name = "approved_at")
    private Instant approvedAt;

    protected StockAdjustment() {
    }

    public StockAdjustment(String code, Warehouse warehouse, String reason) {
        setCode(code);
        this.warehouse = warehouse;
        this.reason = reason;
    }
}
