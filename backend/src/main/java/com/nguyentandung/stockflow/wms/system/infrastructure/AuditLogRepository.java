package com.nguyentandung.stockflow.wms.system.infrastructure;

import com.nguyentandung.stockflow.wms.system.domain.AuditLog;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface AuditLogRepository extends Repository<AuditLog, Long> {

    Optional<AuditLog> findById(Long id);
}
