package com.nguyentandung.stockflow.wms.catalog.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Version;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "unit_conversions")
public class UnitConversion extends AuditableEntity {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", updatable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_unit_id", nullable = false, updatable = false)
    private Unit fromUnit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_unit_id", nullable = false, updatable = false)
    private Unit toUnit;

    @Setter
    @Column(name = "factor", nullable = false, precision = 24, scale = 12)
    private BigDecimal factor = BigDecimal.ONE;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private MasterStatus status = MasterStatus.ACTIVE;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected UnitConversion() {
    }

    public UnitConversion(Unit fromUnit, Unit toUnit) {
        this.fromUnit = fromUnit;
        this.toUnit = toUnit;
    }
}
