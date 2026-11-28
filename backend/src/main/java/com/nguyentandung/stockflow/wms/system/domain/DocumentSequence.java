package com.nguyentandung.stockflow.wms.system.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.BaseEntity;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "document_sequences")
public class DocumentSequence extends BaseEntity {

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 32)
    private DocumentType documentType;

    @Setter
    @Column(name = "sequence_year", nullable = false)
    private int sequenceYear;

    @Setter
    @Column(name = "last_value", nullable = false)
    private long lastValue;

    protected DocumentSequence() {
    }

    public DocumentSequence(DocumentType documentType, int sequenceYear) {
        this.documentType = documentType;
        this.sequenceYear = sequenceYear;
    }
}
