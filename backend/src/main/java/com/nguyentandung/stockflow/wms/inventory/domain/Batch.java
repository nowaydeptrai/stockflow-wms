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
import lombok.Setter;

@Getter
@Entity
@Table(name = "batches")
public class Batch extends AuditableEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Setter
    @Column(name = "batch_number", nullable = false, length = 100)
    private String batchNumber;

    @Setter
    @Column(name = "manufactured_on")
    private LocalDate manufacturedOn;

    @Setter
    @Column(name = "expires_on")
    private LocalDate expiresOn;

    protected Batch() {
    }

    public Batch(Product product, String batchNumber) {
        this.product = product;
        this.batchNumber = batchNumber;
    }
}
