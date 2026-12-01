package com.nguyentandung.stockflow.wms.warehouse.domain;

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
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "locations")
public class Location extends SoftDeletableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false, updatable = false)
    private Warehouse warehouse;

    @Column(name = "code", nullable = false, length = 60, updatable = false)
    private String code;

    @Setter
    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private MasterStatus status = MasterStatus.ACTIVE;

    @Version
    @Column(nullable = false)
    private long version;

    protected Location() {
    }

    public Location(Warehouse warehouse, String code, String name) {
        this.warehouse = warehouse;
        this.code = code;
        this.name = name;
    }
}
