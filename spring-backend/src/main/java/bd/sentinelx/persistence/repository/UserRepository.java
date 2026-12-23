package bd.sentinelx.persistence.repository;

import bd.sentinelx.persistence.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, String> {
}
