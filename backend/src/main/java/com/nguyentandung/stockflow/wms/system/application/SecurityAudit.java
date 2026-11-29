package com.nguyentandung.stockflow.wms.system.application;

import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.system.domain.AuditLog;
import jakarta.persistence.EntityManager;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SecurityAudit {
    private static final ObjectMapper JSON = new ObjectMapper();

    private final EntityManager entities;

    public SecurityAudit(EntityManager entities) {
        this.entities = entities;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long accountId, String action) {
        User actor = accountId == null ? null : entities.getReference(User.class, accountId);
        entities.persist(new AuditLog(actor, action, "AUTH_ACCOUNT",
                accountId == null ? "unknown" : accountId.toString(), null, null));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordWarehouseAccess(long actorId, long userId, long warehouseId, String action) {
        boolean added = "AUTH_WAREHOUSE_ACCESS_ASSIGNED".equals(action);
        recordAdministration(actorId, action, "USER_WAREHOUSE_ACCESS", userId + ":" + warehouseId,
                Map.of("assigned", !added), Map.of("assigned", added));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAdministration(Long actorId, String action, String targetType, String targetId,
            Map<String, ?> before, Map<String, ?> after) {
        User actor = actorId == null ? null : entities.getReference(User.class, actorId);
        ObjectNode afterValues = JSON.valueToTree(after);
        String traceId = MDC.get("traceId");
        if (traceId != null) {
            afterValues.put("traceId", traceId);
        }
        entities.persist(new AuditLog(actor, action, targetType, targetId, JSON.valueToTree(before), afterValues));
    }
}
