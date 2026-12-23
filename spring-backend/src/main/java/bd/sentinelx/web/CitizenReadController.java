package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.EmergencyAlert;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.EmergencyAlertRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.BarcodeLookupService;
import bd.sentinelx.service.ECheckPdfService;
import bd.sentinelx.service.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/citizen")
public class CitizenReadController {

    private static final String[] ALLOWED_ROLES = {"CITIZEN", "POLICE", "CONSUMER_RIGHTS", "ADMIN"};

    private final AuthContext authContext;
    private final CrimeReportRepository crimeReportRepository;
    private final ConsumerComplaintRepository consumerComplaintRepository;
    private final SOSRequestRepository sosRequestRepository;
    private final EmergencyAlertRepository emergencyAlertRepository;
    private final NotificationService notificationService;
    private final BarcodeLookupService barcodeLookupService;
    private final ECheckPdfService eCheckPdfService;
    private final AuditService auditService;
    private final HttpServletRequest request;

    public CitizenReadController(
            AuthContext authContext,
            CrimeReportRepository crimeReportRepository,
            ConsumerComplaintRepository consumerComplaintRepository,
            SOSRequestRepository sosRequestRepository,
            EmergencyAlertRepository emergencyAlertRepository,
            NotificationService notificationService,
            BarcodeLookupService barcodeLookupService,
            ECheckPdfService eCheckPdfService,
            AuditService auditService,
            HttpServletRequest request) {
        this.authContext = authContext;
        this.crimeReportRepository = crimeReportRepository;
        this.consumerComplaintRepository = consumerComplaintRepository;
        this.sosRequestRepository = sosRequestRepository;
        this.emergencyAlertRepository = emergencyAlertRepository;
        this.notificationService = notificationService;
        this.barcodeLookupService = barcodeLookupService;
        this.eCheckPdfService = eCheckPdfService;
        this.auditService = auditService;
        this.request = request;
    }

    @GetMapping("/reports")
    public Map<String, Object> getMyReports() {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        List<CrimeReport> reports = crimeReportRepository.findAll().stream()
                .filter(report -> user.getId().equals(report.getReporterId()))
                .sorted(Comparator.comparing(CrimeReport::getSubmittedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return Map.of("success", true, "reports", reports);
    }

    @GetMapping("/complaints")
    public Map<String, Object> getMyComplaints() {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        List<ConsumerComplaint> complaints = consumerComplaintRepository.findAll().stream()
                .filter(complaint -> user.getId().equals(complaint.getComplainantId()))
                .sorted(Comparator.comparing(ConsumerComplaint::getSubmittedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return Map.of("success", true, "complaints", complaints);
    }

    @GetMapping("/sos/active")
    public Map<String, Object> getActiveSos() {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        SOSRequest activeSos = sosRequestRepository.findAll().stream()
                .filter(sos -> user.getId().equals(sos.getCitizenId()))
                .filter(sos -> !"RESOLVED".equals(sos.getStatus()))
                .max(Comparator.comparing(SOSRequest::getCreatedAt,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("activeSOS", activeSos);
        return response;
    }

    @GetMapping("/emergency-alerts")
    public Map<String, Object> getActiveEmergencyAlerts() {
        authContext.requireRoles(ALLOWED_ROLES);
        String now = ModelNormalizers.utcNowIso();
        List<EmergencyAlert> alerts = emergencyAlertRepository.findAll().stream()
                .filter(alert -> Boolean.TRUE.equals(alert.getIsActive()))
                .filter(alert -> alert.getExpirationTime() != null && alert.getExpirationTime().compareTo(now) > 0)
                .sorted(Comparator.comparing(EmergencyAlert::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return Map.of("success", true, "alerts", alerts);
    }

    @GetMapping("/notifications")
    public Map<String, Object> getNotifications() {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        return Map.of("success", true, "notifications", notificationService.getUserNotifications(user.getId()));
    }

    @GetMapping("/barcode/{barcode}")
    public Map<String, Object> lookupBarcode(@PathVariable String barcode) {
        authContext.requireRoles(ALLOWED_ROLES);
        return barcodeLookupService.lookup(barcode);
    }

    @GetMapping("/consumer/rewards/{complaintId}/e-check.pdf")
    public ResponseEntity<?> downloadRewardCertificate(@PathVariable String complaintId) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        ConsumerComplaint complaint = consumerComplaintRepository.findById(complaintId).orElse(null);
        if (complaint == null
                || !user.getId().equals(complaint.getComplainantId())
                || complaint.getRewardAmount() == null
                || complaint.getRewardAmount() <= 0) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Reward payment certificate is not available for this case."));
        }
        String fileName = "DNCRP-Reward-Certificate-" + complaint.getTrackingNumber() + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .body(eCheckPdfService.createCertificate(complaint, user));
    }

    @PostMapping("/notifications/{notificationId}/read")
    public Map<String, Object> markNotificationRead(@PathVariable String notificationId) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        notificationService.markAsRead(notificationId, user.getId());
        return Map.of("success", true);
    }

    @PostMapping("/sos/resolve")
    public ResponseEntity<Map<String, Object>> resolveActiveSos(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Object rawSosId = body == null ? null : body.get("sosId");
        String sosId = isTruthy(rawSosId) ? rawSosId.toString() : null;
        SOSRequest activeSos = sosRequestRepository.findAll().stream()
                .filter(sos -> !"RESOLVED".equals(sos.getStatus()))
                .filter(sos -> sosId == null || sosId.equals(sos.getId()))
                .filter(sos -> sosId != null || user.getId().equals(sos.getCitizenId()))
                .findFirst()
                .orElse(null);

        if (activeSos != null && !user.getId().equals(activeSos.getCitizenId())
                && "CITIZEN".equals(user.getRole())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("success", false, "message", "Permission denied."));
        }
        if (activeSos == null) {
            return ResponseEntity.ok(Map.of("success", true, "message", "No active SOS beacon found."));
        }

        activeSos.setStatus("RESOLVED");
        activeSos.setNotes((activeSos.getNotes() == null ? "" : activeSos.getNotes())
                + " [Resolved/Stood Down by Citizen]");
        sosRequestRepository.save(activeSos);
        auditService.log(
                user.getId(),
                user.getFullName(),
                user.getRole(),
                "EMERGENCY_SOS_RESOLVED_BY_CITIZEN",
                "SOS_DISPATCH",
                "Citizen marked their active emergency SOS as safe / resolved.",
                "SUCCESS",
                activeSos.getId(),
                request.getRemoteAddr());
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Emergency SOS beacon resolved. You are marked safe."));
    }

    private static boolean isTruthy(Object value) {
        if (value == null) return false;
        if (value instanceof Boolean bool) return bool;
        if (value instanceof Number number) return number.doubleValue() != 0.0;
        if (value instanceof String string) return !string.isEmpty();
        return true;
    }
}
