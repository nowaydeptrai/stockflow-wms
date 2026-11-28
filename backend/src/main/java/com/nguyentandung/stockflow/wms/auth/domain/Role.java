package com.nguyentandung.stockflow.wms.auth.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "roles")
public class Role extends AuditableEntity {

    @Setter
    @Column(name = "code", nullable = false, length = 60)
    private String code;

    @Setter
    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @ManyToMany
    @JoinTable(name = "role_permissions",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    private Set<Permission> permissions = new HashSet<>();

    protected Role() {
    }

    public Role(String code, String name) {
        this.code = code;
        this.name = name;
    }
}
