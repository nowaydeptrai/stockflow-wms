package com.nguyentandung.stockflow.wms.issuing.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Customer;
import com.nguyentandung.stockflow.wms.sales.domain.SalesOrder;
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
@Table(name = "goods_issues")
public class GoodsIssue extends BusinessDocument {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_order_id")
    private SalesOrder salesOrder;

    @Setter
    @Column(name = "issued_at")
    private Instant issuedAt;

    protected GoodsIssue() {
    }

    public GoodsIssue(String code, Warehouse warehouse) {
        setCode(code);
        this.warehouse = warehouse;
    }
}
