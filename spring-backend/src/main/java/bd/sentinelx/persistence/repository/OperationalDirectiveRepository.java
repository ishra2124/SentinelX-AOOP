package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.OperationalDirective;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OperationalDirectiveRepository extends JpaRepository<OperationalDirective, String> {
}
