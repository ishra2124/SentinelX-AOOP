package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.NotificationItem;
import bd.sentinelx.persistence.entity.OperationalDirective;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.NotificationItemRepository;
import bd.sentinelx.persistence.repository.OperationalDirectiveRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DemonstrationAIPredictionServiceTest {

    @Mock private CrimeReportRepository crimeReports;
    @Mock private SOSRequestRepository sosRequests;
    @Mock private OperationalDirectiveRepository directives;
    @Mock private UserRepository users;
    @Mock private NotificationItemRepository notifications;
    @Mock private NotificationService notificationService;
    @Mock private AuditService auditService;
    @Mock private GeocodingService geocodingService;

    private DemonstrationAIPredictionService service;

    @BeforeEach
    void setUp() {
        service = new DemonstrationAIPredictionService(
                crimeReports, sosRequests, directives, users, notifications,
                notificationService, auditService, geocodingService);
    }

    @Test
    void returnsDemonstrationPredictionsAndAppliesCaseInsensitiveFilters() {
        List<Map<String, Object>> all = service.getPredictions(null, null);
        assertEquals(3, all.size());
        assertEquals("PRED-DHK-GUL-001", all.get(0).get("id"));
        assertEquals("EXTREME", service.getPredictions("dhaka", "mirpur").get(0)
                .get("predictedRiskLevel"));
        assertTrue(service.getPredictions("Sylhet", null).isEmpty());
        assertNotNull(all.get(0).get("modelInfo"));
    }

    @Test
    void generatedPredictionUsesEmpiricalFieldsRiskFactorsAndDeterministicBounds() {
        when(crimeReports.findAll()).thenReturn(List.of());
        Map<String, Object> prediction = service.generatePredictiveAnalysis(
                "Dhaka", "Gulshan", "2026-12-24T20:00:00Z", "THEFT_ROBBERY",
                "Heavy Monsoon", true);

        assertEquals("Dhaka", prediction.get("targetDistrict"));
        assertEquals("Gulshan", prediction.get("targetThana"));
        assertTrue(((Number) prediction.get("riskProbability")).doubleValue() >= 0.20);
        assertTrue(((Number) prediction.get("riskProbability")).doubleValue() <= 0.96);
        assertEquals(4, ((List<?>) prediction.get("factors")).size());
        assertEquals(14820, ((Map<?, ?>) prediction.get("modelInfo")).get("trainedOnIncidentsCount"));
        assertEquals(23.7925, prediction.get("latitude"));
        assertEquals("Heavy Monsoon", prediction.get("weatherContext"));
        assertNotNull(prediction.get("recommendedPatrolStrategy"));
    }

    @Test
    void liveRiskMatrixUsesBenchmarksOnColdStartAndComputesDynamicResourceAdvice() {
        when(crimeReports.findAll()).thenReturn(List.of());
        assertEquals(6, service.getComparativeRiskMatrix().size());
        assertEquals(3, service.getResourceAllocationAdvice().size());
    }

    @Test
    void automatedTriggerEngineFallsBackToRepresentativeSosAndIncidentSignals() {
        when(sosRequests.findAll()).thenReturn(List.of());
        when(crimeReports.findAll()).thenReturn(List.of());
        Map<String, Object> triggers = service.getAutomatedTriggers();
        assertEquals(3, triggers.get("totalTriggers"));
        assertEquals(1, ((List<?>) triggers.get("sosClusters")).size());
        assertEquals(2, ((List<?>) triggers.get("incidentSpikes")).size());
    }

    @Test
    void directiveWritesOperationalRecordNotificationsAndAudit() {
        User admin = user("admin-1", "ADMIN", "National Command");
        User officer = user("officer-1", "POLICE", "Gulshan Police Station, Dhaka");
        officer.setDesignation("Inspector");
        officer.setBadgeNumber("BD-42");
        NotificationItem notification = new NotificationItem();
        when(users.findAll()).thenReturn(List.of(officer));
        when(notificationService.notifyPoliceThana(anyList(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(notification));

        Map<String, Object> issued = service.issueOperationalDirective(admin, Map.of(
                "targetDistrict", "Dhaka", "targetThana", "Gulshan",
                "predictedRiskLevel", "CRITICAL", "recommendedUnits", 4));

        assertTrue(((String) issued.get("directiveCode")).matches("DIR-DHA-GUL-\\d{4}-\\d{3}"));
        assertEquals("ACTIVE", issued.get("status"));
        assertEquals(800, issued.get("radiusMeters"));
        assertEquals("ADMIN_DIRECTIVE", notification.getType());
        assertEquals("CRITICAL", notification.getSeverity());
        verify(directives).save(any(OperationalDirective.class));
        verify(notifications).saveAll(List.of(notification));
        verify(auditService).log(
                "admin-1", "National Command", "ADMIN", "ISSUE_OPERATIONAL_DIRECTIVE",
                issued.get("directiveCode").toString(),
                "Admin issued CRITICAL directive (" + issued.get("directiveCode")
                        + ") to Gulshan (1 officers notified).",
                "SUCCESS", null, null);
    }

    @Test
    void defaultPredictionIsNonNullForUnknownCrimeType() {
        when(crimeReports.findAll()).thenReturn(List.of());
        Map<String, Object> prediction = service.generatePredictiveAnalysis(
                "Unknown district", "Unknown thana", null, "OTHER", null, false);
        assertEquals("OTHER", prediction.get("crimeType"));
        assertFalse(((String) prediction.get("recommendedAction")).isBlank());
        assertNotNull(prediction.get("modelInfo"));
    }

    private static User user(String id, String role, String station) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setFullName("National Command");
        user.setStationOrThana(station);
        return user;
    }
}
