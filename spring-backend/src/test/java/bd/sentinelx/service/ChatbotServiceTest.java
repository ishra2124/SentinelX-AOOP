package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.BarcodeVerificationRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.EmergencyAlertRepository;
import bd.sentinelx.persistence.repository.ShopReputationRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ChatbotServiceTest {
    private CrimeReportRepository crimeReports;
    private ConsumerComplaintRepository complaints;
    private EmergencyAlertRepository emergencyAlerts;
    private ShopReputationRepository shops;
    private BarcodeVerificationRepository barcodes;
    private ChatbotService.GeminiHttpGateway gateway;
    private ChatbotService service;
    private User user;

    @BeforeEach
    void setUp() {
        crimeReports = mock(CrimeReportRepository.class);
        complaints = mock(ConsumerComplaintRepository.class);
        emergencyAlerts = mock(EmergencyAlertRepository.class);
        shops = mock(ShopReputationRepository.class);
        barcodes = mock(BarcodeVerificationRepository.class);
        gateway = mock(ChatbotService.GeminiHttpGateway.class);
        when(crimeReports.findAll()).thenReturn(List.of());
        when(complaints.findAll()).thenReturn(List.of());
        when(emergencyAlerts.findAll()).thenReturn(List.of());
        when(shops.findAll()).thenReturn(List.of());
        service = new ChatbotService(
                crimeReports, complaints, emergencyAlerts, shops, barcodes,
                gateway, "", "", "gemini-2.5-flash");
        user = new User();
        user.setId("citizen-1");
        user.setFullName("Test Citizen");
        user.setRole("CITIZEN");
    }

    @Test
    void emptyMessageReturnsExactQuickActionPayload() {
        Map<String, Object> result = service.processMessage(user, "  ", List.of());

        assertEquals("SentinelX Local NLU", result.get("engine"));
        assertEquals(List.of(), result.get("actions"));
        assertTrue(((List<?>) result.get("suggestions")).contains("Track my latest case"));
    }

    @Test
    void liveComplaintContextProducesStatusCardAndLocalFallback() {
        ConsumerComplaint complaint = new ConsumerComplaint();
        complaint.setId("complaint-1");
        complaint.setComplainantId("citizen-1");
        complaint.setTrackingNumber("DNCRP-DHA-2026-100");
        complaint.setShopName("Test Shop");
        complaint.setProductName("Baby Milk");
        complaint.setStatus("SUBMITTED");
        complaint.setWorkflowQueue("INTAKE");
        when(complaints.findAll()).thenReturn(List.of(complaint));

        Map<String, Object> result = service.processMessage(
                user, "Track DNCRP-DHA-2026-100", List.of());

        List<?> actions = (List<?>) result.get("actions");
        Map<?, ?> card = actions.stream()
                .map(action -> (Map<?, ?>) action)
                .filter(action -> "CASE_STATUS_CARD".equals(action.get("type")))
                .findFirst()
                .orElseThrow();
        assertEquals("CASE_STATUS_CARD", card.get("type"));
        assertEquals("DNCRP-DHA-2026-100", card.get("trackingNumber"));
        assertTrue(result.get("reply").toString().contains("live status"));
    }

    @Test
    void rewardIntentProducesCalculatorAndPrefillActions() {
        Map<String, Object> result = service.processMessage(
                user, "Shop in Uttara charged 2450 BDT for 1850 BDT expired baby milk", List.of());

        List<?> actions = (List<?>) result.get("actions");
        assertTrue(actions.stream()
                .map(action -> (Map<?, ?>) action)
                .anyMatch(action -> "REWARD_CALCULATOR_CARD".equals(action.get("type"))));
        assertTrue(actions.stream()
                .map(action -> (Map<?, ?>) action)
                .anyMatch(action -> "PREFILL_CONSUMER_COMPLAINT".equals(action.get("type"))));
        assertTrue(result.get("reply").toString().contains("25%"));
    }

    @Test
    void geminiHttpBoundaryCascadeReturnsGroundedGeminiReply() {
        service = new ChatbotService(
                crimeReports, complaints, emergencyAlerts, shops, barcodes,
                gateway, "test-primary", "", "gemini-2.5-flash");
        when(gateway.post(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(new ChatbotService.GeminiHttpResult(503, null),
                        new ChatbotService.GeminiHttpResult(200,
                                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Grounded reply\"}]}}]}"));

        Map<String, Object> result = service.processMessage(
                user, "How can I make a crime report?", List.of());

        assertEquals("Grounded reply", result.get("reply"));
        assertEquals("Sentinel Prime Civic & Legal Intelligence", result.get("engine"));
    }
}
