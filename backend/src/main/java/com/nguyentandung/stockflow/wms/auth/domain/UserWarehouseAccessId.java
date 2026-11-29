package com.nguyentandung.stockflow.wms.auth.domain;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record UserWarehouseAccessId(@Column(name = "user_id") Long userId,
        @Column(name = "warehouse_id") Long warehouseId) implements Serializable {}
