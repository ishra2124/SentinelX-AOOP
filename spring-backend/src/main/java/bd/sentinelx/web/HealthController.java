package bd.sentinelx.web;

import bd.sentinelx.persistence.model.ModelNormalizers;
import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    private final DataSource dataSource;

    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        try (var connection = dataSource.getConnection()) {
            return Map.of(
                    "status", "OK",
                    "platform", "SentinelX - AI-Assisted Public Safety & Consumer Protection Platform",
                    "jurisdiction", "People's Republic of Bangladesh",
                    "databaseEngine", connection.getMetaData().getDatabaseProductName(),
                    "databaseConnected", connection.isValid(2),
                    "timestamp", ModelNormalizers.utcNowIso());
        } catch (SQLException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Database health check failed",
                    exception);
        }
    }
}
