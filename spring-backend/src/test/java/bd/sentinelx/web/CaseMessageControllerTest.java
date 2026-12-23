package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bd.sentinelx.persistence.entity.CaseMessage;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.CaseMessageRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.JurisdictionService;
import bd.sentinelx.service.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class CaseMessageControllerTest {

    private AuthContext authContext;
    private CaseMessageRepository messages;
    private CrimeReportRepository crimeReports;
    private ConsumerComplaintRepository complaints;
    private JurisdictionService jurisdictionService;
    private NotificationService notifications;
    private AuditService auditService;
    private HttpServletRequest request;
    private User user;
    private CaseMessageController controller;

    @BeforeEach
    void setUp() {
        authContext = mock(AuthContext.class);
        messages = mock(CaseMessageRepository.class);
        crimeReports = mock(CrimeReportRepository.class);
        complaints = mock(ConsumerComplaintRepository.class);
        jurisdictionService = mock(JurisdictionService.class);
        notifications = mock(NotificationService.class);
        auditService = mock(AuditService.class);
        request = mock(HttpServletRequest.class);
        user = user("citizen-1", "CITIZEN");
        when(authContext.currentUser()).thenReturn(user);
        when(crimeReports.findAll()).thenReturn(List.of());
        when(complaints.findAll()).thenReturn(List.of());
        when(messages.findAll()).thenReturn(List.of());
        when(messages.save(any(CaseMessage.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        controller = new CaseMessageController(
                authContext,
                messages,
                crimeReports,
                complaints,
                jurisdictionService,
                notifications,
                auditService,
                request);
    }

    @Test
    void getResolvesInternalIdListsChronologicallyAndRepairsAliasMessageIds() {
        CrimeReport report = crimeReport("report-1", "CR-2026-1", "citizen-1");
        when(crimeReports.findAll()).thenReturn(List.of(report));
        CaseMessage newest = message("msg-new", "report-1", "2026-01-02T00:00:00Z");
        CaseMessage oldest = message("msg-old", "CR-2026-1", "2026-01-01T00:00:00Z");
        CaseMessage unrelated = message("msg-unrelated", "other-case", "2026-01-01T00:00:00Z");
        when(messages.findAll()).thenReturn(List.of(newest, unrelated, oldest));

        ResponseEntity<Map<String, Object>> response = controller.getMessages(" report-1 ");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("CR-2026-1", response.getBody().get("caseId"));
        assertEquals(2, response.getBody().get("count"));
        @SuppressWarnings("unchecked")
        List<CaseMessage> result = (List<CaseMessage>) response.getBody().get("messages");
        assertEquals(List.of("msg-old", "msg-new"), result.stream().map(CaseMessage::getId).toList());
        assertEquals("CR-2026-1", newest.getCaseId());
        verify(messages).saveAll(List.of(newest));
    }

    @Test
    void citizenCannotReadSomeoneElsesCaseAndGetsFlaskErrorBody() {
        when(crimeReports.findAll()).thenReturn(List.of(crimeReport("r1", "CR-1", "citizen-2")));

        ResponseEntity<Map<String, Object>> response = controller.getMessages("CR-1");

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(
                "Access Denied: You are not authorized to view messages for this case.",
                response.getBody().get("error"));
        verify(messages, never()).findAll();
    }

    @Test
    void policeCanAccessAssignedCrimeCaseWithoutThanaMatch() {
        user.setRole("POLICE");
        user.setId("officer-1");
        CrimeReport report = crimeReport("r1", "CR-1", "citizen-1");
        report.setAssignedOfficerId("officer-1");
        report.setThana("Uttara");
        when(crimeReports.findAll()).thenReturn(List.of(report));

        ResponseEntity<Map<String, Object>> response = controller.getMessages("CR-1");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(jurisdictionService, never()).isSameThana(any(), any());
    }

    @Test
    void consumerRightsAccessUsesPortedDistrictHelpers() {
        user.setRole("CONSUMER_RIGHTS");
        ConsumerComplaint complaint = complaint("comp-1", "DNCRP-1", "citizen-1", "Chattogram");
        when(complaints.findAll()).thenReturn(List.of(complaint));
        when(jurisdictionService.getConsumerOfficerDistrict(user)).thenReturn("Chittagong");
        when(jurisdictionService.isConsumerDistrictMatch("Chittagong", "Chattogram")).thenReturn(true);

        ResponseEntity<Map<String, Object>> response = controller.getMessages("DNCRP-1");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(jurisdictionService).getConsumerOfficerDistrict(user);
        verify(jurisdictionService).isConsumerDistrictMatch("Chittagong", "Chattogram");
    }

    @Test
    void postRequiresMessageOrAttachmentWithExactFlaskErrorBody() {
        ResponseEntity<Map<String, Object>> response = controller.postMessage("CR-1", Map.of("message", "  "));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("Message body or attachment is required.", response.getBody().get("error"));
        verify(messages, never()).save(any(CaseMessage.class));
    }

    @Test
    void citizenPostSavesCanonicalMessageNotifiesOfficerAndAudits() {
        user.setFullName("Test Citizen");
        user.setDesignation("Volunteer");
        CrimeReport report = crimeReport("report-1", "CR-2026-1", "citizen-1");
        report.setAssignedOfficerId("officer-1");
        when(crimeReports.findAll()).thenReturn(List.of(report));

        ResponseEntity<Map<String, Object>> response = controller.postMessage(
                "report-1",
                Map.of("message", "  Please review this update.  ", "caseType", "crime"));

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(true, response.getBody().get("success"));
        CaseMessage created = (CaseMessage) response.getBody().get("message");
        assertNotNull(created.getId());
        assertEquals("CR-2026-1", created.getCaseId());
        assertEquals("CRIME", created.getCaseType());
        assertEquals("Please review this update.", created.getMessage());
        assertEquals("Volunteer", created.getSenderBadge());
        verify(messages).save(created);
        verify(notifications).createCaseNotification(
                "officer-1",
                "Citizen Reply on Case CR-2026-1",
                "Test Citizen replied: \"Please review this update.\"",
                "CR-2026-1");
        verify(auditService).log(
                "citizen-1",
                "Test Citizen",
                "CITIZEN",
                "CASE_MESSAGE_SENT",
                "CASE_MESSAGE",
                "Sent case message on CRIME [CR-2026-1]. Official Notice: False",
                "SUCCESS",
                "CR-2026-1",
                "127.0.0.1");
    }

    @Test
    void citizenCannotPostConsumerTypeToCrimeCase() {
        when(crimeReports.findAll()).thenReturn(List.of(crimeReport("r1", "CR-1", "citizen-1")));

        ResponseEntity<Map<String, Object>> response = controller.postMessage(
                "CR-1", Map.of("message", "hello", "caseType", "CONSUMER"));

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(
                "Access Denied: You are not authorized to post messages to this case.",
                response.getBody().get("error"));
        verify(messages, never()).save(any(CaseMessage.class));
    }

    @Test
    void attachmentOnlyConsumerOfficialNoticeNotifiesComplainant() {
        user.setRole("CONSUMER_RIGHTS");
        user.setFullName("Officer");
        ConsumerComplaint complaint = complaint("comp-1", "DNCRP-1", "citizen-1", "Dhaka");
        when(complaints.findAll()).thenReturn(List.of(complaint));
        when(jurisdictionService.getConsumerOfficerDistrict(user)).thenReturn("Dhaka");
        when(jurisdictionService.isConsumerDistrictMatch("Dhaka", "Dhaka")).thenReturn(true);

        ResponseEntity<Map<String, Object>> response = controller.postMessage(
                "comp-1",
                Map.of(
                        "attachmentUrl", "/files/hearing.pdf",
                        "attachmentName", "hearing.pdf",
                        "isOfficialNotice", true));

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        CaseMessage created = (CaseMessage) response.getBody().get("message");
        assertEquals("", created.getMessage());
        assertEquals("/files/hearing.pdf", created.getAttachmentUrl());
        assertEquals(true, created.getIsOfficialNotice());
        verify(notifications).createComplaintNotification(
                "citizen-1",
                "⚖️ Official Hearing Notice - DNCRP-1",
                "Officer (DNCRP): \"[Attachment: hearing.pdf]\"",
                "DNCRP-1");
    }

    @Test
    void adminCanPostToUnresolvedCaseWithoutCounterpartNotification() {
        user.setRole("ADMIN");
        user.setFullName("Administrator");

        ResponseEntity<Map<String, Object>> response = controller.postMessage(
                "legacy-case", Map.of("message", "System note"));

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        CaseMessage created = (CaseMessage) response.getBody().get("message");
        assertEquals("legacy-case", created.getCaseId());
        assertEquals("CRIME", created.getCaseType());
        verify(notifications, never()).createCaseNotification(any(), any(), any(), any());
        verify(notifications, never()).createComplaintNotification(any(), any(), any(), any());
    }

    @Test
    void falseIsNotTruthyButNonemptyStringIsTruthyForOfficialNotice() {
        user.setRole("ADMIN");

        ResponseEntity<Map<String, Object>> response = controller.postMessage(
                "legacy-case", Map.of("message", "Notice", "isOfficialNotice", "false"));

        CaseMessage created = (CaseMessage) response.getBody().get("message");
        assertEquals(true, created.getIsOfficialNotice());
        assertFalse(created.getMessage().isEmpty());
    }

    @Test
    void getAndPostHttpMappingsReturnTheExpectedJsonResponses() throws Exception {
        when(crimeReports.findAll()).thenReturn(List.of(crimeReport("r1", "CR-1", "citizen-1")));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        mockMvc.perform(get("/api/cases/r1/messages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.caseId").value("CR-1"))
                .andExpect(jsonPath("$.count").value(0));

        mockMvc.perform(post("/api/cases/r1/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello from HTTP\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message.message").value("Hello from HTTP"))
                .andExpect(jsonPath("$.message.caseId").value("CR-1"));
    }

    private static User user(String id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setFullName("Citizen");
        return user;
    }

    private static CrimeReport crimeReport(String id, String caseId, String reporterId) {
        CrimeReport report = new CrimeReport();
        report.setId(id);
        report.setCaseId(caseId);
        report.setReporterId(reporterId);
        return report;
    }

    private static ConsumerComplaint complaint(
            String id, String trackingNumber, String complainantId, String district) {
        ConsumerComplaint complaint = new ConsumerComplaint();
        complaint.setId(id);
        complaint.setTrackingNumber(trackingNumber);
        complaint.setComplainantId(complainantId);
        complaint.setShopDistrict(district);
        return complaint;
    }

    private static CaseMessage message(String id, String caseId, String timestamp) {
        CaseMessage message = new CaseMessage();
        message.setId(id);
        message.setCaseId(caseId);
        message.setTimestamp(timestamp);
        return message;
    }
}
