package com.nguyentandung.stockflow.wms.repository.system;

import com.nguyentandung.stockflow.wms.entity.system.AuditLog;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface AuditLogRepository extends Repository<AuditLog, Long> {

    Optional<AuditLog> findById(Long id);
}
