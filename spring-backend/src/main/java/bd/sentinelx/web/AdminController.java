package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.service.AdminOperationsService;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.DemonstrationAIPredictionService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final String PREDICTION_DISCLAIMER =
            "Demonstration Prediction - Model results for strategic planning and resource deployment evaluation.";

    private final AdminOperationsService adminOperations;
    private final DemonstrationAIPredictionService predictionService;
    private final AuthContext authContext;
    private final AuditService auditService;

    public AdminController(
            AdminOperationsService adminOperations,
            DemonstrationAIPredictionService predictionService,
            AuthContext authContext,
            AuditService auditService) {
        this.adminOperations = adminOperations;
        this.predictionService = predictionService;
        this.authContext = authContext;
        this.auditService = auditService;
    }

    @ModelAttribute
    public void requireAdministrator() {
        authContext.requireRoles("ADMIN");
    }

    @GetMapping("/system-overview")
    public Map<String, Object> systemOverview() {
        return adminOperations.systemOverview();
    }

    @GetMapping("/users")
    public Map<String, Object> users() {
        return adminOperations.users();
    }

    @DeleteMapping("/users/{userId}")
    public Map<String, Object> deleteUser(
            @PathVariable String userId,
            HttpServletRequest request) {
        return adminOperations.deleteUser(userId, authContext.currentUser(), request.getRemoteAddr());
    }

    @PatchMapping("/users/{userId}/assigned-district")
    public Map<String, Object> updateAssignedDistrict(
            @PathVariable String userId,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        String district = text(body == null ? null : body.get("assignedDistrict"));
        return adminOperations.updateAssignedDistrict(
                userId, district, authContext.currentUser(), request.getRemoteAddr());
    }

    @PostMapping("/users")
    public ResponseEntity<Map<String, Object>> createUser(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminOperations.createUser(
                body == null ? Map.of() : body, authContext.currentUser(), request.getRemoteAddr()));
    }

    @GetMapping("/ai-predictions")
    public Map<String, Object> aiPredictions(
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String thana) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("disclaimer", PREDICTION_DISCLAIMER);
        response.put("predictions", predictionService.getPredictions(district, thana));
        response.put("riskMatrix", predictionService.getComparativeRiskMatrix());
        response.put("resourceAllocations", predictionService.getResourceAllocationAdvice());
        response.put("directives", predictionService.getDirectives(null));
        response.put("automatedTriggers", predictionService.getAutomatedTriggers());
        return response;
    }

    @PostMapping("/ai-predictions/generate")
    public Map<String, Object> generateAiScenario(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        Map<String, Object> data = body == null ? Map.of() : body;
        String district = text(data.get("district"));
        String thana = text(data.get("thana"));
        if (blank(district) || blank(thana)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Target District and Thana are required.");
        }
        Map<String, Object> prediction = predictionService.generatePredictiveAnalysis(
                district.trim(),
                thana.trim(),
                text(data.get("targetDate")),
                text(data.get("crimeType")),
                text(data.get("weather")),
                Boolean.TRUE.equals(data.get("isFestival")));
        User user = authContext.currentUser();
        auditService.log(user.getId(), user.getFullName(), user.getRole(),
                "GENERATE_AI_SCENARIO_PREDICTION", district + "/" + thana,
                "Admin generated AI crime risk forecast for [" + thana + ", " + district
                        + "]. Risk Score: [" + prediction.get("predictedRiskLevel") + "].",
                "SUCCESS", null, request.getRemoteAddr());
        return Map.of("success", true, "prediction", prediction);
    }

    @PostMapping("/ai-predictions/directives")
    public ResponseEntity<Map<String, Object>> issueDirective(
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> data = body == null ? Map.of() : body;
        if (blank(text(data.get("targetDistrict"))) || blank(text(data.get("targetThana")))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "targetDistrict and targetThana are required to issue an operational directive.");
        }
        Map<String, Object> directive =
                predictionService.issueOperationalDirective(authContext.currentUser(), data);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "message", "Operational directive (" + directive.get("directiveCode") + ") issued to "
                        + directive.get("targetThana") + " police.",
                "directive", directive));
    }

    @PostMapping("/ai-predictions/fast-track-sos-directive")
    public ResponseEntity<Map<String, Object>> fastTrackSosDirective(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        Map<String, Object> data = body == null ? Map.of() : body;
        String targetDistrict = valueOr(text(data.get("targetDistrict")), "Dhaka");
        String targetThana = valueOr(text(data.get("targetThana")), "Gulshan");
        Object beaconsCount = data.containsKey("activeBeaconsCount") ? data.get("activeBeaconsCount") : 2;
        Map<String, Object> directivePayload = new LinkedHashMap<>();
        directivePayload.put("targetDistrict", targetDistrict);
        directivePayload.put("targetThana", targetThana);
        directivePayload.put("predictedRiskLevel", "CRITICAL");
        directivePayload.put("primaryRiskCrimeType", "THEFT_ROBBERY");
        directivePayload.put("timeWindow", "Immediate Surge Response (Next 30 Mins)");
        directivePayload.put("recommendedAction", "🚨 EMERGENCY SOS CLUSTER FAST-TRACK: " + beaconsCount
                + " active distress beacons clustered in " + targetThana
                + ". Deploy 4 rapid response interceptors, initiate perimeter checks, and reinforce wireless telemetry with district command.");
        directivePayload.put("recommendedUnits", 4);
        directivePayload.put("latitude", data.get("latitude"));
        directivePayload.put("longitude", data.get("longitude"));
        Map<String, Object> directive =
                predictionService.issueOperationalDirective(authContext.currentUser(), directivePayload);
        User user = authContext.currentUser();
        auditService.log(user.getId(), user.getFullName(), user.getRole(),
                "FAST_TRACK_SOS_DIRECTIVE", targetDistrict + "/" + targetThana,
                "Admin fast-tracked emergency operational directive [" + directive.get("directiveCode")
                        + "] for SOS cluster in [" + targetThana + "].",
                "SUCCESS", text(directive.get("directiveCode")), request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "message", "🚨 Emergency Fast-Track Directive (" + directive.get("directiveCode")
                        + ") dispatched to " + targetThana + " police.",
                "directive", directive));
    }

    @GetMapping("/ai-predictions/directives")
    public Map<String, Object> directives() {
        return Map.of("success", true, "directives", predictionService.getDirectives(null));
    }

    @GetMapping("/reports")
    public Map<String, Object> reports() {
        return adminOperations.reports();
    }

    @PostMapping("/audit-logs/log-export")
    public Map<String, Object> logAuditExport(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        return adminOperations.logAuditExport(
                body == null ? null : body.get("recordCount"),
                authContext.currentUser(), request.getRemoteAddr());
    }

    @GetMapping("/audit-logs")
    public Map<String, Object> auditLogs(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "250") String limit) {
        int parsedLimit;
        try {
            parsedLimit = Integer.parseInt(limit);
        } catch (NumberFormatException exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Internal Server Error: Unable to complete request.");
        }
        return adminOperations.auditLogs(role, action, parsedLimit);
    }

    @GetMapping("/security-config")
    public Map<String, Object> securityConfig() {
        return adminOperations.securityConfig();
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String valueOr(String value, String fallback) {
        return value == null ? fallback : value;
    }
}
