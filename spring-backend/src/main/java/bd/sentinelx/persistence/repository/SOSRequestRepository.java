package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.SOSRequest;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SOSRequestRepository extends JpaRepository<SOSRequest, String> {
}
