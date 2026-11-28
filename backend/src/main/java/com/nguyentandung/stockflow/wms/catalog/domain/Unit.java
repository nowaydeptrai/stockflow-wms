package com.nguyentandung.stockflow.wms.catalog.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.SoftDeletableEntity;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "units")
public class Unit extends SoftDeletableEntity {

    @Setter
    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Setter
    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private MasterStatus status = MasterStatus.ACTIVE;

    protected Unit() {
    }

    public Unit(String code, String name) {
        this.code = code;
        this.name = name;
    }
}
