package com.nguyentandung.stockflow.wms.shared.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@MappedSuperclass
public abstract class SoftDeletableEntity extends AuditableEntity {

    @Setter
    @Column(name = "deleted_at")
    private Instant deletedAt;
}
