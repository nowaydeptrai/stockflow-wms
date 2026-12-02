package com.nguyentandung.stockflow.wms.inventory.domain;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.shared.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;

@Getter
@Entity
@Table(name = "batches")
public class Batch extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "batch_number", nullable = false, length = 100, updatable = false)
    private String batchNumber;

    @Column(name = "manufactured_on", updatable = false)
    private LocalDate manufacturedOn;

    @Column(name = "expires_on", updatable = false)
    private LocalDate expiresOn;

    protected Batch() {
    }

    public Batch(Product product, String batchNumber, LocalDate manufacturedOn, LocalDate expiresOn) {
        this.product = product;
        this.batchNumber = batchNumber;
        this.manufacturedOn = manufacturedOn;
        this.expiresOn = expiresOn;
    }
}
