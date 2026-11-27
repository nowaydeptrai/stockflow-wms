package com.nguyentandung.stockflow.wms.entity.auth;

import com.nguyentandung.stockflow.wms.entity.shared.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "permissions")
public class Permission extends BaseEntity {

    @Setter
    @Column(name = "code", nullable = false, length = 100)
    private String code;

    @Setter
    @Column(name = "name", nullable = false, length = 150)
    private String name;

    protected Permission() {
    }

    public Permission(String code, String name) {
        this.code = code;
        this.name = name;
    }
}
