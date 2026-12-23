package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.ShopReputation;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.ShopReputationRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.EmailService;
import bd.sentinelx.service.JurisdictionService;
import bd.sentinelx.service.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ConsumerRoutesControllerTest {

    private AuthContext authContext;
    private ConsumerComplaintRepository complaintRepository;
    private ShopReputationRepository shopRepository;
    private UserRepository userRepository;
    private JurisdictionService jurisdictionService;
    private AuditService auditService;
    private NotificationService notificationService;
    private EmailService emailService;
    private HttpServletRequest request;
    private ConsumerRoutesController controller;
    private MockMvc mockMvc;
    private User user;

    @BeforeEach
    void setUp() {
        authContext = org.mockito.Mockito.mock(AuthContext.class);
        complaintRepository = org.mockito.Mockito.mock(ConsumerComplaintRepository.class);
        shopRepository = org.mockito.Mockito.mock(ShopReputationRepository.class);
        userRepository = org.mockito.Mockito.mock(UserRepository.class);
        jurisdictionService = org.mockito.Mockito.mock(JurisdictionService.class);
        auditService = org.mockito.Mockito.mock(AuditService.class);
        notificationService = org.mockito.Mockito.mock(NotificationService.class);
        emailService = org.mockito.Mockito.mock(EmailService.class);
        request = org.mockito.Mockito.mock(HttpServletRequest.class);
        controller = new ConsumerRoutesController(
                authContext, complaintRepository, shopRepository, userRepository,
                jurisdictionService, auditService, notificationService, emailService,
                new ObjectMapper(), request);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        user = user("officer-1", "CONSUMER_RIGHTS", "Complaint Intake Officer");
        when(authContext.requireRoles(any(String[].class))).thenReturn(user);
    }

    @Test
    void intakeOfficerCannotClaimDispute() {
        ConsumerComplaint complaint = complaint("case-1", "SUBMITTED", "Dhaka");
        when(complaintRepository.findById("case-1")).thenReturn(Optional.of(complaint));

        ResponseEntity<Map<String, Object>> response = controller.claimComplaint("case-1");

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(
                "Complaint Intake Officers review, hand over, or reject disputes; they do not take charge of cases.",
                response.getBody().get("error"));
        verify(complaintRepository, never()).save(any(ConsumerComplaint.class));
    }

    @Test
    void invalidFineAmountIsRejectedBeforeComplaintLookup() {
        ResponseEntity<Map<String, Object>> response = controller.updateComplaintStatus(
                "missing", Map.of("status", "RESOLVED", "fineAmount", "not-a-number"));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("Fine amount must be a valid non-negative number.",
                response.getBody().get("error"));
        verify(complaintRepository, never()).findById(anyString());
    }

    @Test
    void complaintFiltersKeepIntakeQueueAndApplyCaseInsensitiveSqlLikeDistrict() {
        ConsumerComplaint dhaka = complaint("case-dhaka", "SUBMITTED", "Dhaka");
        dhaka.setWorkflowQueue("INTAKE");
        ConsumerComplaint chattogram = complaint("case-ctg", "SUBMITTED", "Chattogram");
        chattogram.setWorkflowQueue("INTAKE");
        when(complaintRepository.findAll(any(Sort.class))).thenReturn(List.of(dhaka, chattogram));
        when(jurisdictionService.getConsumerOfficerDistrict(user)).thenReturn("dhaka");
        when(jurisdictionService.isConsumerDistrictMatch("dhaka", "Dhaka")).thenReturn(true);
        when(jurisdictionService.isConsumerDistrictMatch("dhaka", "Chattogram")).thenReturn(false);

        Map<String, Object> response = controller.getComplaints(
                "jurisdiction", null, "dha%", null, null);

        @SuppressWarnings("unchecked")
        List<ConsumerComplaint> selected = (List<ConsumerComplaint>) response.get("complaints");
        assertEquals(List.of(dhaka), selected);
        assertEquals("jurisdiction", response.get("scope"));
        assertEquals("", response.get("officerStation"));
    }

    @Test
    void dashboardFallsBackToAllShopsWhenJurisdictionHasNoShopMatches() {
        ConsumerComplaint submitted = complaint("case-1", "SUBMITTED", "Dhaka");
        ShopReputation shop = new ShopReputation();
        shop.setVerifiedFinesCount(2);
        when(complaintRepository.findAll()).thenReturn(List.of(submitted));
        when(shopRepository.findAll()).thenReturn(List.of(shop));
        when(jurisdictionService.parseConsumerJurisdiction(""))
                .thenReturn(new JurisdictionService.ConsumerJurisdiction("", ""));
        when(jurisdictionService.getConsumerOfficerDistrict(user)).thenReturn("dhaka");
        when(jurisdictionService.isConsumerDistrictMatch("dhaka", "Dhaka")).thenReturn(true);
        when(jurisdictionService.isConsumerInJurisdiction(anyString(), any(), any())).thenReturn(false);

        @SuppressWarnings("unchecked")
        Map<String, Object> stats = (Map<String, Object>) controller.dashboardSummary("jurisdiction")
                .get("stats");

        assertEquals(1L, stats.get("newComplaints"));
        assertEquals(1, stats.get("totalRegisteredShops"));
        assertEquals(1L, stats.get("penalizedShopsCount"));
        assertTrue(stats.get("jurisdiction").equals("National Directorate HQ"));
        assertFalse(stats.containsKey("scope"));
    }

    @Test
    void allEightNonBarcodeOperationsAreRegisteredAsHttpRoutes() throws Exception {
        when(complaintRepository.findAll()).thenReturn(List.of());
        when(complaintRepository.findAll(any(Sort.class))).thenReturn(List.of());
        when(shopRepository.findAll()).thenReturn(List.of());
        when(shopRepository.findAll(any(Sort.class))).thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of());
        when(complaintRepository.save(any(ConsumerComplaint.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(shopRepository.save(any(ShopReputation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        user.setRole("ADMIN");
        mockMvc.perform(get("/api/consumer/dashboard-summary"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/consumer/complaints"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/consumer/officers"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/consumer/shops"))
                .andExpect(status().isOk());

        user.setRole("CONSUMER_RIGHTS");
        user.setDesignation("Investigation Officer");
        ConsumerComplaint claim = complaint("claim", "UNDER_REVIEW", "Dhaka");
        when(complaintRepository.findById("claim")).thenReturn(Optional.of(claim));
        mockMvc.perform(post("/api/consumer/complaints/claim/claim"))
                .andExpect(status().isOk());

        user.setRole("ADMIN");
        ConsumerComplaint statusCase = complaint("status", "SUBMITTED", "Dhaka");
        when(complaintRepository.findById("status")).thenReturn(Optional.of(statusCase));
        when(userRepository.findById("citizen-1")).thenReturn(Optional.empty());
        mockMvc.perform(post("/api/consumer/complaints/status/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        ConsumerComplaint rewardCase = complaint("reward", "RESOLVED", "Dhaka");
        rewardCase.setRewardStatus("FINE_COLLECTED");
        when(complaintRepository.findById("reward")).thenReturn(Optional.of(rewardCase));
        mockMvc.perform(post("/api/consumer/complaints/reward/reward-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rewardStatus\":\"REWARD_CALCULATED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/consumer/shops")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopName\":\"Shop\",\"tradeLicenseOrBIN\":\"BIN-1\","
                                + "\"district\":\"Dhaka\",\"thana\":\"Gulshan\"}"))
                .andExpect(status().isCreated());
    }

    private static User user(String id, String role, String designation) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setDesignation(designation);
        user.setFullName("Test Officer");
        user.setStationOrThana("");
        return user;
    }

    private static ConsumerComplaint complaint(String id, String status, String district) {
        ConsumerComplaint complaint = new ConsumerComplaint();
        complaint.setId(id);
        complaint.setTrackingNumber("TRK-" + id);
        complaint.setComplainantId("citizen-1");
        complaint.setComplainantName("Citizen");
        complaint.setComplainantPhone("01700000000");
        complaint.setShopName("Example Shop");
        complaint.setShopDistrict(district);
        complaint.setShopThana("Central");
        complaint.setProductName("Rice");
        complaint.setIssueType("OVERCHARGING");
        complaint.setStatus(status);
        complaint.setWorkflowQueue("INTAKE");
        complaint.setSubmittedAt("2026-01-01T00:00:00Z");
        return complaint;
    }
}
