package com.nguyentandung.stockflow.wms.sales.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Customer;
import com.nguyentandung.stockflow.wms.shared.persistence.BusinessDocument;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "sales_orders")
public class SalesOrder extends BusinessDocument {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    protected SalesOrder() {
    }

    public SalesOrder(String code, Customer customer) {
        setCode(code);
        this.customer = customer;
    }
}
