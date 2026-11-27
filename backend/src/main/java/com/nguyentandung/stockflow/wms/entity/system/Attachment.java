package com.nguyentandung.stockflow.wms.entity.system;

import com.nguyentandung.stockflow.wms.entity.auth.User;
import com.nguyentandung.stockflow.wms.entity.shared.CreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "attachments")
public class Attachment extends CreatedEntity {

    @Setter
    @Column(name = "entity_type", nullable = false, length = 80)
    private String entityType;

    @Setter
    @Column(name = "entity_id", nullable = false, length = 120)
    private String entityId;

    @Setter
    @Column(name = "object_key", nullable = false, length = 512)
    private String objectKey;

    @Setter
    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Setter
    @Column(name = "content_type", nullable = false, length = 150)
    private String contentType;

    @Setter
    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploaded_by", nullable = false)
    private User uploadedBy;

    protected Attachment() {
    }

    public Attachment(
            String entityType,
            String entityId,
            String objectKey,
            String fileName,
            String contentType,
            long sizeBytes,
            User uploadedBy) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.objectKey = objectKey;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.uploadedBy = uploadedBy;
    }
}
