package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.EmergencyAlert;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmergencyAlertRepository extends JpaRepository<EmergencyAlert, String> {
}
