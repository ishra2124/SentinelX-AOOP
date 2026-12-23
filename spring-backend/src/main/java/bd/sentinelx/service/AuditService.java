package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.AuditLog;
import bd.sentinelx.persistence.repository.AuditLogRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import bd.sentinelx.persistence.model.ModelNormalizers;

@Service
public class AuditService {

    private static final Set<String> PASSIVE_IGNORED_ACTIONS =
            Set.of("QUERY_AI_PREDICTIONS", "ACCESS_CRIME_STATISTICS");

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public AuditLog log(
            String userId,
            String userName,
            String userRole,
            String action,
            String resource,
            String details,
            String status,
            String resourceId,
            String ipAddress) {
        if (PASSIVE_IGNORED_ACTIONS.contains(action)) {
            return null;
        }

        AuditLog log = new AuditLog();
        log.setId("audit-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 4));
        log.setTimestamp(ModelNormalizers.utcNowIso());
        log.setUserId(userId);
        log.setUserName(userName);
        log.setUserRole(userRole);
        log.setAction(action);
        log.setResource(resource);
        log.setResourceId(resourceId);
        log.setIpAddress(ipAddress == null || ipAddress.isBlank() ? "127.0.0.1" : ipAddress);
        log.setStatus(status == null ? "SUCCESS" : status);
        log.setDetails(details);
        return auditLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> getLogs(String userRole, String action, int limit) {
        return auditLogRepository.findAll().stream()
                .filter(log -> !PASSIVE_IGNORED_ACTIONS.contains(log.getAction()))
                .filter(log -> userRole == null || userRole.isBlank() || userRole.equals(log.getUserRole()))
                .filter(log -> action == null || action.isBlank()
                        || log.getAction().toLowerCase().contains(action.toLowerCase()))
                .sorted(Comparator.comparing(AuditLog::getTimestamp,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .toList();
    }
}
