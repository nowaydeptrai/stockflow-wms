package com.nguyentandung.stockflow.wms.auth.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;

@Getter
@Entity
@Table(name = "user_warehouse_access")
public class UserWarehouseAccess {
    @EmbeddedId
    private UserWarehouseAccessId id;

    @Column(name = "assigned_by", nullable = false, updatable = false)
    private Long assignedBy;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    protected UserWarehouseAccess() {}
}
