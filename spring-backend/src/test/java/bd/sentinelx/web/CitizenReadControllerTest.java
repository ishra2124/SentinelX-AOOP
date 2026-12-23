package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.EmergencyAlertRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.BarcodeLookupService;
import bd.sentinelx.service.ECheckPdfService;
import bd.sentinelx.service.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CitizenReadControllerTest {

    private AuthContext authContext;
    private CrimeReportRepository crimeReports;
    private ConsumerComplaintRepository complaints;
    private SOSRequestRepository sosRequests;
    private EmergencyAlertRepository emergencyAlerts;
    private NotificationService notifications;
    private BarcodeLookupService barcodeLookupService;
    private ECheckPdfService eCheckPdfService;
    private AuditService auditService;
    private HttpServletRequest request;
    private CitizenReadController controller;
    private User currentUser;

    @BeforeEach
    void setUp() {
        authContext = mock(AuthContext.class);
        crimeReports = mock(CrimeReportRepository.class);
        complaints = mock(ConsumerComplaintRepository.class);
        sosRequests = mock(SOSRequestRepository.class);
        emergencyAlerts = mock(EmergencyAlertRepository.class);
        notifications = mock(NotificationService.class);
        barcodeLookupService = mock(BarcodeLookupService.class);
        eCheckPdfService = mock(ECheckPdfService.class);
        auditService = mock(AuditService.class);
        request = mock(HttpServletRequest.class);
        currentUser = new User();
        currentUser.setId("citizen-1");
        when(authContext.requireRoles(any(String[].class))).thenReturn(currentUser);
        controller = new CitizenReadController(
                authContext, crimeReports, complaints, sosRequests, emergencyAlerts,
                notifications, barcodeLookupService, eCheckPdfService, auditService, request);
    }

    @Test
    void reportsAreLimitedToCurrentUserAndOrderedNewestFirst() {
        CrimeReport newest = report("report-new", "citizen-1", "2026-04-02T10:00:00Z");
        CrimeReport older = report("report-old", "citizen-1", "2026-04-01T10:00:00Z");
        CrimeReport anotherCitizen = report("report-other", "citizen-2", "2026-04-03T10:00:00Z");
        when(crimeReports.findAll()).thenReturn(List.of(older, anotherCitizen, newest));

        @SuppressWarnings("unchecked")
        List<CrimeReport> result = (List<CrimeReport>) controller.getMyReports().get("reports");

        assertEquals(List.of("report-new", "report-old"),
                result.stream().map(CrimeReport::getId).toList());
    }

    @Test
    void notificationReadDelegatesWithAuthenticatedOwner() {
        Map<String, Object> response = controller.markNotificationRead("notification-1");

        assertEquals(true, response.get("success"));
        verify(notifications).markAsRead("notification-1", "citizen-1");
    }

    @Test
    void barcodeLookupRequiresCitizenAreaAccessAndDelegatesCode() {
        when(barcodeLookupService.lookup("8941100349281"))
                .thenReturn(Map.of("success", true, "found", false));

        assertEquals(Map.of("success", true, "found", false),
                controller.lookupBarcode("8941100349281"));
        verify(barcodeLookupService).lookup("8941100349281");
    }

    @Test
    void rewardCertificateIsReturnedAsAnAttachmentForTheOwningCitizen() {
        ConsumerComplaint complaint = new ConsumerComplaint();
        complaint.setId("complaint-1");
        complaint.setTrackingNumber("DNCRP-DHA-2026-1234");
        complaint.setComplainantId("citizen-1");
        complaint.setRewardAmount(250.0);
        when(complaints.findById("complaint-1")).thenReturn(java.util.Optional.of(complaint));
        byte[] pdf = "%PDF-1.4".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        when(eCheckPdfService.createCertificate(complaint, currentUser)).thenReturn(pdf);

        var response = controller.downloadRewardCertificate("complaint-1");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
        assertEquals("attachment; filename=\"DNCRP-Reward-Certificate-DNCRP-DHA-2026-1234.pdf\"",
                response.getHeaders().getFirst("Content-Disposition"));
        assertEquals(pdf, response.getBody());
    }

    @Test
    void rewardCertificateIsUnavailableToNonOwnerOrWithoutReward() {
        ConsumerComplaint complaint = new ConsumerComplaint();
        complaint.setId("complaint-1");
        complaint.setComplainantId("citizen-2");
        complaint.setRewardAmount(250.0);
        when(complaints.findById("complaint-1")).thenReturn(java.util.Optional.of(complaint));

        var response = controller.downloadRewardCertificate("complaint-1");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        verify(eCheckPdfService, never()).createCertificate(complaint, currentUser);
    }

    @Test
    void citizenCanResolveTheirOwnSosAndAuditTheAction() {
        currentUser.setFullName("Test Citizen");
        currentUser.setRole("CITIZEN");
        SOSRequest sos = new SOSRequest();
        sos.setId("sos-1");
        sos.setCitizenId("citizen-1");
        sos.setStatus("SOS_SENT");
        sos.setNotes("Dispatch contacted");
        when(sosRequests.findAll()).thenReturn(List.of(sos));
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");

        var response = controller.resolveActiveSos(Map.of());

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("RESOLVED", sos.getStatus());
        assertEquals("Dispatch contacted [Resolved/Stood Down by Citizen]", sos.getNotes());
        verify(sosRequests).save(sos);
        verify(auditService).log(
                "citizen-1",
                "Test Citizen",
                "CITIZEN",
                "EMERGENCY_SOS_RESOLVED_BY_CITIZEN",
                "SOS_DISPATCH",
                "Citizen marked their active emergency SOS as safe / resolved.",
                "SUCCESS",
                "sos-1",
                "127.0.0.1");
    }

    @Test
    void citizenCannotResolveAnotherUsersSos() {
        currentUser.setRole("CITIZEN");
        SOSRequest sos = new SOSRequest();
        sos.setId("sos-other");
        sos.setCitizenId("citizen-2");
        sos.setStatus("SOS_SENT");
        when(sosRequests.findAll()).thenReturn(List.of(sos));

        var response = controller.resolveActiveSos(Map.of("sosId", "sos-other"));

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals("SOS_SENT", sos.getStatus());
        verify(sosRequests, never()).save(sos);
    }

    private static CrimeReport report(String id, String reporterId, String submittedAt) {
        CrimeReport report = new CrimeReport();
        report.setId(id);
        report.setReporterId(reporterId);
        report.setSubmittedAt(submittedAt);
        return report;
    }
}
