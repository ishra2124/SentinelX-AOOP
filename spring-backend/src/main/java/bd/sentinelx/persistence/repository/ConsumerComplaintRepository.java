package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsumerComplaintRepository extends JpaRepository<ConsumerComplaint, String> {
}
