package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.CrimeReport;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrimeReportRepository extends JpaRepository<CrimeReport, String> {
}
