package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.BarcodeVerification;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarcodeVerificationRepository extends JpaRepository<BarcodeVerification, String> {
}
