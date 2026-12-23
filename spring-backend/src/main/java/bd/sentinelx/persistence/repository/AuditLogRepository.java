package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, String> {
}
