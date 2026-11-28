package com.nguyentandung.stockflow.wms.shared.persistence;

import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

@Getter
@MappedSuperclass
public abstract class BusinessDocument extends AuditableEntity {

    @Setter
    @Column(name = "code", nullable = false, length = 60)
    private String code;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private DocumentStatus status = DocumentStatus.DRAFT;

    @Setter
    @Column(name = "note", columnDefinition = "text")
    private String note;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
