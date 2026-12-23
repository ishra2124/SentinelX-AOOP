package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import bd.sentinelx.persistence.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    @Test
    void createsAndDecodesHs256ClaimsUsedByTheFlaskBackend() {
        JwtService jwtService = new JwtService(new ObjectMapper(), "test-secret", 24);
        User user = new User();
        user.setId("user-123");
        user.setNidNumber("1234567890");
        user.setFullName("Test Citizen");
        user.setRole("CITIZEN");
        user.setDepartment("Public");

        Map<String, Object> claims = jwtService.decode(jwtService.createToken(user));

        assertEquals("user-123", claims.get("id"));
        assertEquals("1234567890", claims.get("nidNumber"));
        assertEquals("Test Citizen", claims.get("fullName"));
        assertEquals("CITIZEN", claims.get("role"));
        assertEquals("Public", claims.get("department"));
    }

    @Test
    void rejectsTamperedToken() {
        JwtService jwtService = new JwtService(new ObjectMapper(), "test-secret", 24);
        User user = new User();
        user.setId("user-123");
        String token = jwtService.createToken(user);
        int firstSeparator = token.indexOf('.');
        int lastSeparator = token.lastIndexOf('.');
        String tamperedToken = token.substring(0, firstSeparator + 1)
                + "e30" + token.substring(lastSeparator);

        assertThrows(JwtService.InvalidTokenException.class, () -> jwtService.decode(tamperedToken));
    }
}
