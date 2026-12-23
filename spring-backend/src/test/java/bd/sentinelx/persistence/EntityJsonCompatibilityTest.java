package bd.sentinelx.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bd.sentinelx.persistence.entity.BarcodeVerification;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.ShopReputation;
import bd.sentinelx.persistence.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;

class EntityJsonCompatibilityTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void userJsonKeepsPythonFieldCasingAndOmitsCredentials() throws Exception {
        User user = new User();
        user.setId("user-1");
        user.setFullName("A Citizen");
        user.setNidNumber("123");
        user.setNidVerified(true);
        user.setEmailVerified(false);
        user.setPasswordHash("hash-secret");
        user.setEmailVerificationCode("code-secret");

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(user));

        assertTrue(json.has("fullName"));
        assertTrue(json.has("nidNumber"));
        assertTrue(json.has("isNIDVerified"));
        assertTrue(json.has("isEmailVerified"));
        assertFalse(json.has("passwordHash"));
        assertFalse(json.has("emailVerificationCode"));
        assertFalse(json.has("FullName"));
    }

    @Test
    void reportJsonFieldsStayArraysAndMalformedStoredJsonNormalizesToEmptyArray() throws Exception {
        CrimeReport report = new CrimeReport();
        report.setEvidence(objectMapper.createArrayNode().add("photo.jpg"));
        report.setInvestigationUpdates(objectMapper.createArrayNode());

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(report));
        assertTrue(json.get("evidence").isArray());
        assertEquals("photo.jpg", json.get("evidence").get(0).asText());
        assertTrue(json.get("investigationUpdates").isArray());
        assertFalse(json.has("evidenceJson"));

        var brokenReport = new CrimeReport();
        brokenReport.setEvidenceJson("{invalid");
        ArrayNode normalized = (ArrayNode) brokenReport.getEvidence();
        assertTrue(normalized.isEmpty());
    }

    @Test
    void sosStationAndUnitKeepExistingDisplayFallbacks() throws Exception {
        SOSRequest request = new SOSRequest();
        request.setLocationName("Dhanmondi, Dhaka");
        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(request));

        assertEquals("Dhanmondi Police Station, Dhaka", json.get("assignedStation").asText());
        assertEquals("Patrol Unit Dispatched", json.get("assignedUnit").asText());
    }

    @Test
    void modelTableNamesRetainPythonNamesRatherThanFormalSchemaAliases() {
        assertEquals("shops", ShopReputation.class.getAnnotation(Table.class).name());
        assertEquals("barcode_registry", BarcodeVerification.class.getAnnotation(Table.class).name());
    }
}
