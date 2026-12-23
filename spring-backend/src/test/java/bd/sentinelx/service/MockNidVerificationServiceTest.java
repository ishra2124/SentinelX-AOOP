package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;

class MockNidVerificationServiceTest {

    private final MockNidVerificationService service = new MockNidVerificationService();

    @Test
    void keepsPredefinedRegistryRecordsAndVerificationShape() {
        Map<String, Object> result = service.verifyNid("19922692015000123", "1992-05-14");

        assertEquals(true, result.get("verified"));
        assertEquals("Tanvir Hossain", result.get("fullNameEn"));
        assertEquals("1992-05-14", result.get("dob"));
        assertEquals("MOCK_VERIFICATION", result.get("verificationSource"));
    }

    @Test
    void rejectsUnsupportedNidLength() {
        assertThrows(IllegalArgumentException.class,
                () -> service.verifyNid("12345", "2000-01-01"));
    }
}
