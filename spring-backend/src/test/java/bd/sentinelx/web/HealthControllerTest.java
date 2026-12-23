package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.h2.jdbcx.JdbcDataSource;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HealthControllerTest {

    @Test
    void healthReturnsTheConfiguredPlatformMetadata() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:health-test");
        dataSource.setUser("sa");
        Map<String, Object> response = new HealthController(dataSource).health();

        assertEquals("OK", response.get("status"));
        assertEquals("SentinelX - AI-Assisted Public Safety & Consumer Protection Platform",
                response.get("platform"));
        assertEquals("People's Republic of Bangladesh", response.get("jurisdiction"));
        assertEquals("H2", response.get("databaseEngine"));
        assertEquals(true, response.get("databaseConnected"));
        assertNotNull(response.get("timestamp"));
    }
}
