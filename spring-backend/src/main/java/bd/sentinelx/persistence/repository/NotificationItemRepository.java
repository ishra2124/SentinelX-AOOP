package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.NotificationItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationItemRepository extends JpaRepository<NotificationItem, String> {
}
