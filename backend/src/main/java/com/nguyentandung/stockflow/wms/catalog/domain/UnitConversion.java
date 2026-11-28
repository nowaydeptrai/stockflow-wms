package com.nguyentandung.stockflow.wms.catalog.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.AuditableEntity;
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
@Table(name = "unit_conversions")
public class UnitConversion extends AuditableEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_unit_id", nullable = false)
    private Unit fromUnit;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_unit_id", nullable = false)
    private Unit toUnit;

    @Setter
    @Column(name = "factor", nullable = false, precision = 24, scale = 12)
    private BigDecimal factor = BigDecimal.ONE;

    protected UnitConversion() {
    }

    public UnitConversion(Unit fromUnit, Unit toUnit) {
        this.fromUnit = fromUnit;
        this.toUnit = toUnit;
    }
}
