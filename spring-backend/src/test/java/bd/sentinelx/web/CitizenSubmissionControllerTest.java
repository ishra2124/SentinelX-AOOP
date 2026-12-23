package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.GeocodingService;
import bd.sentinelx.service.JurisdictionService;
import bd.sentinelx.service.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class CitizenSubmissionControllerTest {

    private AuthContext authContext;
    private CrimeReportRepository crimeReports;
    private ConsumerComplaintRepository complaints;
    private SOSRequestRepository sosRequests;
    private UserRepository users;
    private GeocodingService geocoding;
    private JurisdictionService jurisdiction;
    private NotificationService notifications;
    private AuditService audit;
    private HttpServletRequest request;
    private User currentUser;
    private CitizenSubmissionController controller;

    @BeforeEach
    void setUp() {
        authContext = mock(AuthContext.class);
        crimeReports = mock(CrimeReportRepository.class);
        complaints = mock(ConsumerComplaintRepository.class);
        sosRequests = mock(SOSRequestRepository.class);
        users = mock(UserRepository.class);
        geocoding = mock(GeocodingService.class);
        jurisdiction = mock(JurisdictionService.class);
        notifications = mock(NotificationService.class);
        audit = mock(AuditService.class);
        request = mock(HttpServletRequest.class);
        currentUser = new User();
        currentUser.setId("citizen-1");
        currentUser.setFullName("Test Citizen");
        currentUser.setNidNumber("19922692015000123");
        currentUser.setPhone("+8801700000001");
        currentUser.setRole("CITIZEN");
        currentUser.setStationOrThana("Dhanmondi, Dhaka");
        when(authContext.requireRoles(any(String[].class))).thenReturn(currentUser);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(users.findAll()).thenReturn(List.of());
        when(crimeReports.save(any(CrimeReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(complaints.save(any(ConsumerComplaint.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(sosRequests.save(any(SOSRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        controller = new CitizenSubmissionController(
                authContext,
                crimeReports,
                complaints,
                sosRequests,
                users,
                geocoding,
                jurisdiction,
                notifications,
                audit,
                new ObjectMapper(),
                request);
    }

    @Test
    void missingCrimeReportFieldsReturnBadRequestWithoutSideEffects() {
        var response = controller.submitCrimeReport(Map.of("title", "Missing details"));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verify(crimeReports, never()).save(any(CrimeReport.class));
        verify(notifications, never()).createCaseNotification(anyString(), anyString(), anyString(), any());
    }

    @Test
    void crimeReportIsGeocodedSavedAndNotified() {
        when(geocoding.resolveCoordinates("Dhanmondi 27", "Dhanmondi", "Dhaka", null, null))
                .thenReturn(new GeocodingService.Coordinates(23.7538, 90.3756));
        when(jurisdiction.findOfficersForStation(List.of(), "Dhanmondi")).thenReturn(List.of());

        var response = controller.submitCrimeReport(Map.of(
                "crimeType", "THEFT",
                "title", "Phone theft",
                "description", "A phone was stolen.",
                "locationName", "Dhanmondi 27",
                "district", "Dhaka",
                "thana", "Dhanmondi",
                "severity", "HIGH",
                "requestConfidentiality", true,
                "evidence", List.of(Map.of("name", "photo.jpg"))));
        CrimeReport report = (CrimeReport) response.getBody().get("report");

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("THEFT", report.getCrimeType());
        assertEquals("SUBMITTED", report.getStatus());
        assertEquals(23.7538, report.getLatitude());
        assertEquals(90.3756, report.getLongitude());
        assertEquals(true, report.getRequestConfidentiality());
        assertEquals(1, report.getEvidence().size());
        assertNull(response.getBody().get("assignedOfficer"));
        verify(notifications).createCaseNotification(
                "citizen-1",
                "Crime Report Lodged (" + report.getCaseId() + ")",
                "Your report \"Phone theft\" has been registered with status SUBMITTED and placed in "
                        + "the shared Dhanmondi Police Station queue. Tracking case ID is "
                        + report.getCaseId() + ".",
                report.getId());
    }

    @Test
    void consumerComplaintPersistsPriceEvidenceAndNotifiesComplainant() {
        var response = controller.submitConsumerComplaint(Map.of(
                "shopName", "Example Store",
                "shopDistrict", "Dhaka",
                "shopThana", "Dhanmondi",
                "productName", "Rice",
                "issueType", "PRICE_GOUGING",
                "pricePaid", 120.0,
                "mrp", 100.0,
                "description", "The shop charged above the marked price."));
        ConsumerComplaint complaint = (ConsumerComplaint) response.getBody().get("complaint");

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("INTAKE", complaint.getWorkflowQueue());
        assertEquals("SUBMITTED", complaint.getStatus());
        assertEquals(120.0, complaint.getPricePaid());
        assertEquals(100.0, complaint.getMrp());
        assertEquals("Dhanmondi, Dhaka", complaint.getShopAddress());
        verify(notifications).createComplaintNotification(
                "citizen-1",
                "Complaint Registered: " + complaint.getTrackingNumber(),
                "Your complaint regarding Example Store has been received by the Consumer Rights Directorate.",
                complaint.getId());
    }

    @Test
    void sosUsesCoveringStationAndPersistsCitizenAndCoordinateData() {
        when(geocoding.resolveCoordinates("Dhanmondi", null, null, 23.75, 90.37))
                .thenReturn(new GeocodingService.Coordinates(23.75, 90.37));
        when(jurisdiction.determineSosStation(
                List.of(), "Dhanmondi", 23.75, 90.37, "Dhanmondi, Dhaka"))
                .thenReturn("Dhanmondi Police Station, Dhaka");
        when(jurisdiction.extractThanaKeyword("Dhanmondi Police Station, Dhaka"))
                .thenReturn("Dhanmondi");
        when(jurisdiction.findOfficersForStation(List.of(), "Dhanmondi Police Station, Dhaka"))
                .thenReturn(List.of());

        var response = controller.triggerSos(Map.of(
                "locationName", "Dhanmondi",
                "latitude", 23.75,
                "longitude", 90.37));
        SOSRequest sos = (SOSRequest) response.getBody().get("sos");

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("citizen-1", sos.getCitizenId());
        assertEquals("SOS_SENT", sos.getStatus());
        assertEquals("Dhanmondi Police Station, Dhaka", sos.getAssignedStation());
        assertEquals(23.75, sos.getLatitude());
        verify(notifications).createSosNotification(
                "citizen-1",
                "🚨 EMERGENCY SOS BROADCAST ACTIVE",
                "Your distress signal has been routed to Dhanmondi Police Station, Dhaka. Police units are alerted.",
                sos.getId());
    }
}
