package bd.sentinelx.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bd.sentinelx.persistence.model.ModelNormalizers;
import org.junit.jupiter.api.Test;

class ModelNormalizersTest {

    @Test
    void normalizesNidToDigitsIncludingUnicodeDecimalDigits() {
        assertEquals("১২৩৪৫6", ModelNormalizers.normalizeNid("NID: ১২৩-৪৫6"));
        assertEquals("", ModelNormalizers.normalizeNid(null));
    }

    @Test
    void normalizesEmailByTrimmingAndLowercasing() {
        assertEquals("person@example.com", ModelNormalizers.normalizeEmail("  Person@Example.COM  "));
        assertEquals("person@example.com", ModelNormalizers.normalizeEmail("\u00a0Person@Example.COM\u00a0"));
        assertEquals("", ModelNormalizers.normalizeEmail(null));
    }

    @Test
    void normalizesBangladeshiPhonePrefixesLikePythonModel() {
        assertEquals("+8801711234567", ModelNormalizers.normalizePhone("0171-123-4567"));
        assertEquals("+8801711234567", ModelNormalizers.normalizePhone("1711234567"));
        assertEquals("+8801711234567", ModelNormalizers.normalizePhone("8801711234567"));
        assertEquals("+8801711234567", ModelNormalizers.normalizePhone("008801711234567"));
        assertEquals("+1234", ModelNormalizers.normalizePhone("12-34"));
        assertEquals("", ModelNormalizers.normalizePhone(null));
    }

    @Test
    void emitsUtcIsoTimestampCompatibleWithModelStringTimestamps() {
        assertTrue(ModelNormalizers.utcNowIso().matches(
                "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,6})?\\+00:00"));
    }
}
