package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.EmergencyAlert;
import bd.sentinelx.persistence.entity.OperationalDirective;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.EmergencyAlertRepository;
import bd.sentinelx.persistence.repository.OperationalDirectiveRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.EmailService;
import bd.sentinelx.service.GeocodingService;
import bd.sentinelx.service.JurisdictionService;
import bd.sentinelx.service.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class PoliceControllerTest {

    @Mock private AuthContext authContext;
    @Mock private CrimeReportRepository crimeReportRepository;
    @Mock private EmergencyAlertRepository emergencyAlertRepository;
    @Mock private OperationalDirectiveRepository directiveRepository;
    @Mock private SOSRequestRepository sosRequestRepository;
    @Mock private UserRepository userRepository;
    @Mock private JurisdictionService jurisdictionService;
    @Mock private GeocodingService geocodingService;
    @Mock private NotificationService notificationService;
    @Mock private AuditService auditService;
    @Mock private EmailService emailService;
    @Mock private HttpServletRequest request;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private User officer;
    private PoliceController controller;

    @BeforeEach
    void setUp() {
        officer = new User();
        officer.setId("officer-1");
        officer.setFullName("Amina Rahman");
        officer.setRole("POLICE");
        officer.setStationOrThana("Uttara Police Station, Dhaka");
        officer.setBadgeNumber("B-10");
        when(authContext.requireRoles("POLICE", "ADMIN")).thenReturn(officer);
        controller = new PoliceController(
                authContext,
                crimeReportRepository,
                emergencyAlertRepository,
                directiveRepository,
                sosRequestRepository,
                userRepository,
                jurisdictionService,
                geocodingService,
                notificationService,
                auditService,
                emailService,
                objectMapper,
                request);
    }

    @Test
    void reportsAreStationScopedAndAssignedCasesRemainVisibleAfterFilters() {
        CrimeReport uttara = report("uttara", "Uttara", "OFFICER_ASSIGNED", null);
        uttara.setDistrict("Dhaka");
        CrimeReport assignedElsewhere = report("assigned", "Banani", "SUBMITTED", "officer-1");
        assignedElsewhere.setDistrict("Dhaka");
        CrimeReport unrelated = report("unrelated", "Banani", "SUBMITTED", "officer-2");
        unrelated.setDistrict("Dhaka");
        when(jurisdictionService.extractThanaKeyword(officer.getStationOrThana())).thenReturn("Uttara");
        when(jurisdictionService.isSameThana(eq(officer.getStationOrThana()), anyString()))
                .thenAnswer(invocation -> "Uttara".equals(invocation.getArgument(1)));
        when(crimeReportRepository.findAll()).thenReturn(List.of(uttara, assignedElsewhere, unrelated));

        Map<String, Object> response = controller.getReports(
                "station", "SUBMITTED", "Dhaka", null, "ALL", "ALL");

        @SuppressWarnings("unchecked")
        List<CrimeReport> reports = (List<CrimeReport>) response.get("reports");
        assertEquals(List.of("uttara", "assigned"), reports.stream().map(CrimeReport::getId).toList());
        assertEquals("Uttara Police Station, Dhaka", response.get("officerStation"));
        assertEquals("Uttara", response.get("stationKeyword"));
        assertEquals("station", response.get("scope"));
    }

    @Test
    void verifyRejectsPoliceOutsideTheirThanaWithoutMutation() {
        CrimeReport report = report("case-1", "Banani", "SUBMITTED", null);
        when(crimeReportRepository.findById("case-1")).thenReturn(Optional.of(report));
        when(jurisdictionService.isSameThana(officer.getStationOrThana(), "Banani")).thenReturn(false);

        ResponseEntity<Map<String, Object>> response = controller.verifyReport(
                "case-1", Map.of("action", "VERIFY"));

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertTrue(response.getBody().get("error").toString().contains("outside their jurisdiction"));
        verify(crimeReportRepository, never()).save(any(CrimeReport.class));
        verify(notificationService, never()).createCaseNotification(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void verificationRecordsStatusHistoryAndNotifiesTheReporter() {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        CrimeReport report = report("case-2", "Uttara", "SUBMITTED", null);
        when(crimeReportRepository.findById("case-2")).thenReturn(Optional.of(report));
        when(jurisdictionService.isSameThana(officer.getStationOrThana(), "Uttara")).thenReturn(true);

        ResponseEntity<Map<String, Object>> response = controller.verifyReport(
                "case-2", Map.of("action", "VERIFY", "notes", "Evidence reviewed."));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("VERIFIED", report.getStatus());
        assertEquals("Evidence reviewed.", report.getVerificationNotes());
        assertEquals(1, report.getInvestigationUpdates().size());
        verify(crimeReportRepository).save(report);
        verify(notificationService).createCaseNotification(
                eq(report.getReporterId()), eq("Case Update: " + report.getCaseId()), anyString(), eq(report.getId()));
        verify(auditService).log(
                eq(officer.getId()), eq(officer.getFullName()), eq(officer.getRole()),
                eq("VERIFY_CRIME_REPORT"), eq(report.getCaseId()), anyString(),
                eq("SUCCESS"), eq(report.getId()), eq("127.0.0.1"));
    }

    @Test
    void selfClaimMovesSubmittedCaseIntoInvestigationAndNotifiesBothParties() {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        CrimeReport report = report("case-3", "Uttara", "SUBMITTED", null);
        when(crimeReportRepository.findById("case-3")).thenReturn(Optional.of(report));
        when(jurisdictionService.isSameThana(officer.getStationOrThana(), "Uttara")).thenReturn(true);

        ResponseEntity<Map<String, Object>> response = controller.assignOrClaimReport("case-3", Map.of());

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("INVESTIGATION", report.getStatus());
        assertEquals(officer.getId(), report.getAssignedOfficerId());
        assertEquals(officer.getFullName(), report.getAssignedOfficerName());
        assertEquals(1, report.getInvestigationUpdates().size());
        verify(notificationService).createCaseNotification(
                eq(report.getReporterId()), anyString(), anyString(), eq(report.getId()));
        verify(notificationService).createCaseNotification(
                eq(officer.getId()), anyString(), anyString(), eq(report.getId()));
        verify(auditService).log(
                eq(officer.getId()), eq(officer.getFullName()), eq(officer.getRole()),
                eq("CLAIM_INVESTIGATION"), eq(report.getCaseId()), anyString(),
                eq("SUCCESS"), eq(report.getId()), eq("127.0.0.1"));
    }

    @Test
    void sosResponseUsesJurisdictionServiceAndBlocksOutOfStationDispatch() {
        SOSRequest sos = new SOSRequest();
        sos.setId("sos-1");
        sos.setCitizenId("citizen-1");
        sos.setLocationName("Banani");
        when(sosRequestRepository.findById("sos-1")).thenReturn(Optional.of(sos));
        when(userRepository.findAll()).thenReturn(List.of(officer));
        when(jurisdictionService.isSosInPoliceJurisdiction(
                officer.getStationOrThana(), sos, List.of(officer))).thenReturn(false);

        ResponseEntity<Map<String, Object>> response = controller.respondToSos(
                "sos-1", Map.of("status", "RESPONDING", "assignedUnit", "Unit 12"));

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertTrue(response.getBody().get("error").toString().contains("outside your station's coverage"));
        verify(sosRequestRepository, never()).save(any(SOSRequest.class));
        verify(notificationService, never()).createSosNotification(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void authorizedSosDispatchPersistsStatusAndNotifiesCitizen() {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        SOSRequest sos = new SOSRequest();
        sos.setId("sos-2");
        sos.setCitizenId("citizen-2");
        sos.setLocationName("Uttara");
        when(sosRequestRepository.findById("sos-2")).thenReturn(Optional.of(sos));
        when(userRepository.findAll()).thenReturn(List.of(officer));
        when(jurisdictionService.isSosInPoliceJurisdiction(
                officer.getStationOrThana(), sos, List.of(officer))).thenReturn(true);

        ResponseEntity<Map<String, Object>> response = controller.respondToSos(
                "sos-2", Map.of("status", "RESPONDING", "assignedUnit", "Unit 3", "notes", "En route."));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("RESPONDING", sos.getStatus());
        assertEquals("Unit 3", sos.getAssignedUnit());
        assertEquals("En route.", sos.getNotes());
        assertTrue(sos.getRespondedAt() != null);
        verify(sosRequestRepository).save(sos);
        verify(notificationService).createSosNotification(
                eq("citizen-2"), anyString(), anyString(), eq("sos-2"));
        verify(auditService).log(
                eq(officer.getId()), eq(officer.getFullName()), eq(officer.getRole()),
                eq("RESPOND_SOS_ALERT"), eq("SOS_DISPATCH"), anyString(),
                eq("SUCCESS"), eq("sos-2"), eq("127.0.0.1"));
    }

    @Test
    void acknowledgeDirectiveDeploysAndAuditsTheDirective() {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        OperationalDirective directive = new OperationalDirective();
        directive.setId("dir-1");
        directive.setDirectiveCode("DIR-1");
        directive.setStatus("ACTIVE");
        when(directiveRepository.findById("dir-1")).thenReturn(Optional.of(directive));

        ResponseEntity<Map<String, Object>> response = controller.takeHeatmapAction(
                Map.of("actionType", "ACKNOWLEDGE_DIRECTIVE", "directiveId", "dir-1"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("DEPLOYED", directive.getStatus());
        assertTrue(directive.getAcknowledgedBy().contains(officer.getFullName()));
        verify(directiveRepository).save(directive);
        verify(auditService).log(
                eq(officer.getId()), eq(officer.getFullName()), eq(officer.getRole()),
                eq("DEPLOY_DIRECTIVE_PATROL"), eq("DIR-1"), anyString(),
                eq("SUCCESS"), eq(null), eq("127.0.0.1"));
    }

    @Test
    void creatingEmergencyAlertReturnsCreatedAndBroadcastsNotifications() {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(emergencyAlertRepository.save(any(EmergencyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        Map<String, Object> body = Map.of(
                "emergencyType", "FLOOD",
                "title", "Road flooding",
                "message", "Avoid the low-lying road.",
                "affectedArea", "Uttara",
                "expirationTime", "2026-12-24T00:00:00Z");

        ResponseEntity<Map<String, Object>> response = controller.createEmergencyAlert(body);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(true, response.getBody().get("success"));
        EmergencyAlert alert = (EmergencyAlert) response.getBody().get("alert");
        assertEquals("FLOOD", alert.getEmergencyType());
        assertEquals(5.0, alert.getRadiusKm());
        verify(notificationService).broadcastEmergencyAlert(
                eq(alert.getTitle()), eq(alert.getMessage()), eq(alert.getId()));
        verify(auditService).log(
                eq(officer.getId()), eq(officer.getFullName()), eq(officer.getRole()),
                eq("PUBLISH_TEMPORARY_EMERGENCY_ALERT"), eq(alert.getAlertCode()),
                anyString(), eq("SUCCESS"), eq(alert.getId()), eq("127.0.0.1"));
    }

    @Test
    void allThirteenPoliceRoutesDispatchThroughSpringMvc() throws Exception {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(jurisdictionService.extractThanaKeyword(anyString())).thenReturn("Uttara");
        when(jurisdictionService.isSameThana(anyString(), anyString())).thenReturn(true);
        when(jurisdictionService.isSosInPoliceJurisdiction(
                eq(officer.getStationOrThana()), any(SOSRequest.class), any()))
                .thenReturn(true);
        when(crimeReportRepository.findAll()).thenReturn(List.of());
        when(sosRequestRepository.findAll()).thenReturn(List.of());
        when(emergencyAlertRepository.findAll()).thenReturn(List.of());
        when(directiveRepository.findAll()).thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of(officer));

        CrimeReport report = report("route-report", "Uttara", "SUBMITTED", null);
        when(crimeReportRepository.findById("route-report")).thenReturn(Optional.of(report));
        when(crimeReportRepository.save(any(CrimeReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findById(report.getReporterId())).thenReturn(Optional.empty());

        SOSRequest sos = new SOSRequest();
        sos.setId("route-sos");
        sos.setCitizenId("citizen-route");
        sos.setLocationName("Uttara");
        when(sosRequestRepository.findById("route-sos")).thenReturn(Optional.of(sos));
        when(sosRequestRepository.save(any(SOSRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EmergencyAlert alert = new EmergencyAlert();
        alert.setId("route-alert");
        alert.setAlertCode("ALERT-1");
        alert.setIsActive(true);
        when(emergencyAlertRepository.findById("route-alert")).thenReturn(Optional.of(alert));
        when(emergencyAlertRepository.save(any(EmergencyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/police/dashboard-summary"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is2xxSuccessful());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/police/reports"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is2xxSuccessful());
        performJson(mvc, "POST", "/api/police/reports/route-report/verify",
                "{\"action\":\"VERIFY\"}");
        performJson(mvc, "POST", "/api/police/reports/route-report/status",
                "{\"status\":\"INVESTIGATION\"}");
        performJson(mvc, "POST", "/api/police/reports/route-report/assign", "{}");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/police/officers"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is2xxSuccessful());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/police/heatmap"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is2xxSuccessful());
        performJson(mvc, "POST", "/api/police/heatmap/action",
                "{\"actionType\":\"DISPATCH_PATROL\",\"locationName\":\"Uttara\"}");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/police/emergency-alerts"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is2xxSuccessful());
        performJson(mvc, "POST", "/api/police/emergency-alerts",
                "{\"emergencyType\":\"FLOOD\",\"title\":\"Flood\",\"message\":\"Warning\","
                        + "\"affectedArea\":\"Uttara\",\"expirationTime\":\"2026-12-24T00:00:00Z\"}");
        performJson(mvc, "POST", "/api/police/emergency-alerts/route-alert/toggle-active", "{}");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/police/sos"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is2xxSuccessful());
        performJson(mvc, "POST", "/api/police/sos/route-sos/respond",
                "{\"status\":\"RESPONDING\"}");
    }

    private static void performJson(MockMvc mvc, String method, String path, String json) throws Exception {
        MockHttpServletRequestBuilder request = "POST".equals(method)
                ? org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                : org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path);
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is2xxSuccessful());
    }

    private static CrimeReport report(String id, String thana, String status, String assignedOfficerId) {
        CrimeReport report = new CrimeReport();
        report.setId(id);
        report.setCaseId("CR-" + id);
        report.setReporterId("citizen-" + id);
        report.setThana(thana);
        report.setDistrict("Dhaka");
        report.setStatus(status);
        report.setAssignedOfficerId(assignedOfficerId);
        report.setSubmittedAt("2026-12-20T08:00:00Z");
        return report;
    }
}
