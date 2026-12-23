package bd.sentinelx.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.AdminOperationsService;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.DemonstrationAIPredictionService;
import bd.sentinelx.service.JwtService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminController.class)
@AutoConfigureMockMvc(addFilters = false)
class AdminControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private AdminOperationsService adminOperations;
    @MockBean private DemonstrationAIPredictionService predictionService;
    @MockBean private AuthContext authContext;
    @MockBean private AuditService auditService;
    @MockBean private JwtService jwtService;
    @MockBean private UserRepository userRepository;

    @BeforeEach
    void setUp() {
        User admin = new User();
        admin.setId("admin-1");
        admin.setRole("ADMIN");
        admin.setFullName("Test Admin");
        when(authContext.currentUser()).thenReturn(admin);
        when(authContext.requireRoles("ADMIN")).thenReturn(admin);
        when(adminOperations.systemOverview()).thenReturn(Map.of("success", true, "stats", Map.of()));
        when(adminOperations.users()).thenReturn(Map.of("success", true, "users", List.of()));
        when(adminOperations.deleteUser(anyString(), any(User.class), anyString()))
                .thenReturn(Map.of("success", true, "deletedUserId", "u1"));
        when(adminOperations.updateAssignedDistrict(anyString(), anyString(), any(User.class), anyString()))
                .thenReturn(Map.of("success", true, "user", Map.of("id", "u1")));
        when(adminOperations.createUser(anyMap(), any(User.class), anyString()))
                .thenReturn(Map.of("success", true, "user", Map.of("id", "u2")));
        when(adminOperations.reports()).thenReturn(Map.of("success", true, "total", 0, "reports", List.of()));
        when(adminOperations.logAuditExport(any(), any(User.class), anyString()))
                .thenReturn(Map.of("success", true));
        when(adminOperations.auditLogs(any(), any(), anyInt()))
                .thenReturn(Map.of("success", true, "totalLogs", 0, "logs", List.of()));
        when(adminOperations.securityConfig()).thenReturn(Map.of("success", true, "config", Map.of()));
        when(predictionService.getPredictions(any(), any())).thenReturn(List.of());
        when(predictionService.getComparativeRiskMatrix()).thenReturn(List.of());
        when(predictionService.getResourceAllocationAdvice()).thenReturn(List.of());
        when(predictionService.getDirectives(any())).thenReturn(List.of());
        when(predictionService.getAutomatedTriggers()).thenReturn(Map.of(
                "sosClusters", List.of(), "incidentSpikes", List.of(), "totalTriggers", 0));
        when(predictionService.generatePredictiveAnalysis(
                anyString(), anyString(), any(), any(), any(), anyBoolean()))
                .thenReturn(Map.of("predictedRiskLevel", "LOW"));
        when(predictionService.issueOperationalDirective(any(User.class), anyMap()))
                .thenReturn(Map.of("directiveCode", "DIR-DHA-GUL-2026-123", "targetThana", "Gulshan"));
    }

    @Test
    void allFourteenAdminOperationsAreMappedAndRespondSuccessfully() throws Exception {
        mockMvc.perform(get("/api/admin/system-overview")).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/users")).andExpect(status().isOk());
        mockMvc.perform(delete("/api/admin/users/u1")).andExpect(status().isOk());
        mockMvc.perform(patch("/api/admin/users/u1/assigned-district")
                .contentType("application/json").content("{\"assignedDistrict\":\"Dhaka\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/users")
                .contentType("application/json").content("{\"fullName\":\"User\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/admin/ai-predictions")).andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/ai-predictions/generate")
                .contentType("application/json").content("{\"district\":\"Dhaka\",\"thana\":\"Gulshan\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/ai-predictions/directives")
                .contentType("application/json")
                .content("{\"targetDistrict\":\"Dhaka\",\"targetThana\":\"Gulshan\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/admin/ai-predictions/fast-track-sos-directive"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/admin/ai-predictions/directives")).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/reports")).andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/audit-logs/log-export")
                .contentType("application/json").content("{\"recordCount\":1}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/audit-logs")).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/security-config")).andExpect(status().isOk());
    }
}
