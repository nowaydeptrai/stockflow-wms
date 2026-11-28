package com.nguyentandung.stockflow.wms.system.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.shared.persistence.CreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "audit_logs")
@Immutable
public class AuditLog extends CreatedEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", updatable = false)
    private User actor;

    @Column(name = "action", nullable = false, length = 80, updatable = false)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 80, updatable = false)
    private String entityType;

    @Column(name = "entity_id", nullable = false, length = 120, updatable = false)
    private String entityId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_values", columnDefinition = "jsonb", updatable = false)
    private JsonNode beforeValues;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_values", columnDefinition = "jsonb", updatable = false)
    private JsonNode afterValues;

    protected AuditLog() {
    }

    public AuditLog(
            User actor,
            String action,
            String entityType,
            String entityId,
            JsonNode beforeValues,
            JsonNode afterValues) {
        this.actor = actor;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.beforeValues = beforeValues;
        this.afterValues = afterValues;
    }
}
