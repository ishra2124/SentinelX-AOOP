package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.CaseMessage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CaseMessageRepository extends JpaRepository<CaseMessage, String> {
}
