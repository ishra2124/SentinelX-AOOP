package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.EmergencyAlert;
import bd.sentinelx.persistence.entity.OperationalDirective;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/police")
public class PoliceController {

    private static final String[] ALLOWED_ROLES = {"POLICE", "ADMIN"};
    private static final Pattern TIME_HOUR = Pattern.compile("T(\\d{2}):");

    private final AuthContext authContext;
    private final CrimeReportRepository crimeReportRepository;
    private final EmergencyAlertRepository emergencyAlertRepository;
    private final OperationalDirectiveRepository directiveRepository;
    private final SOSRequestRepository sosRequestRepository;
    private final UserRepository userRepository;
    private final JurisdictionService jurisdictionService;
    private final GeocodingService geocodingService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final EmailService emailService;
    private final ObjectMapper objectMapper;
    private final HttpServletRequest request;

    public PoliceController(
            AuthContext authContext,
            CrimeReportRepository crimeReportRepository,
            EmergencyAlertRepository emergencyAlertRepository,
            OperationalDirectiveRepository directiveRepository,
            SOSRequestRepository sosRequestRepository,
            UserRepository userRepository,
            JurisdictionService jurisdictionService,
            GeocodingService geocodingService,
            NotificationService notificationService,
            AuditService auditService,
            EmailService emailService,
            ObjectMapper objectMapper,
            HttpServletRequest request) {
        this.authContext = authContext;
        this.crimeReportRepository = crimeReportRepository;
        this.emergencyAlertRepository = emergencyAlertRepository;
        this.directiveRepository = directiveRepository;
        this.sosRequestRepository = sosRequestRepository;
        this.userRepository = userRepository;
        this.jurisdictionService = jurisdictionService;
        this.geocodingService = geocodingService;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.emailService = emailService;
        this.objectMapper = objectMapper;
        this.request = request;
    }

    @GetMapping("/dashboard-summary")
    public Map<String, Object> dashboardSummary() {
        User user = policeUser();
        String now = ModelNormalizers.utcNowIso();
        String thanaKeyword = jurisdictionService.extractThanaKeyword(user.getStationOrThana());
        List<CrimeReport> reports = crimeReportRepository.findAll().stream()
                .filter(report -> "ADMIN".equals(user.getRole()) || isInStationScope(user, report, thanaKeyword))
                .toList();
        List<SOSRequest> sosRequests = sosRequestRepository.findAll().stream()
                .filter(sos -> "ADMIN".equals(user.getRole())
                        || (!isBlank(thanaKeyword) && containsIgnoreCase(sos.getLocationName(), thanaKeyword)))
                .toList();
        List<EmergencyAlert> alerts = emergencyAlertRepository.findAll();
        List<User> users = userRepository.findAll();

        long newReports = reports.stream().filter(report -> oneOf(
                report.getStatus(), "SUBMITTED", "OFFICER_ASSIGNED")).count();
        long pendingVerification = reports.stream().filter(report -> "SUBMITTED".equals(report.getStatus())).count();
        long activeInvestigations = reports.stream().filter(report -> oneOf(
                report.getStatus(), "VERIFIED", "OFFICER_ASSIGNED", "INVESTIGATION")).count();
        long closedCases = reports.stream().filter(report -> "CASE_CLOSED".equals(report.getStatus())).count();
        long stationUnassigned = reports.stream()
                .filter(report -> isBlank(report.getAssignedOfficerId()) && isBlank(report.getAssignedOfficerName()))
                .filter(report -> !oneOf(report.getStatus(), "CASE_CLOSED", "REJECTED"))
                .count();
        long myActiveCases = reports.stream()
                .filter(report -> user.getId().equals(report.getAssignedOfficerId())
                        || (notBlank(report.getAssignedOfficerName())
                        && lower(report.getAssignedOfficerName()).contains(lower(user.getFullName()))))
                .filter(report -> !oneOf(report.getStatus(), "CASE_CLOSED", "REJECTED"))
                .count();
        long activeSos = sosRequests.stream()
                .filter(sos -> !"RESOLVED".equals(sos.getStatus()))
                .filter(sos -> "ADMIN".equals(user.getRole())
                        || jurisdictionService.isSosInPoliceJurisdiction(
                                user.getStationOrThana(), sos, users))
                .count();
        long activeAlerts = alerts.stream()
                .filter(alert -> Boolean.TRUE.equals(alert.getIsActive()))
                .filter(alert -> alert.getExpirationTime() != null && alert.getExpirationTime().compareTo(now) > 0)
                .count();

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("newReports", newReports);
        stats.put("pendingVerification", pendingVerification);
        stats.put("activeInvestigations", activeInvestigations);
        stats.put("closedCases", closedCases);
        stats.put("activeSOS", activeSos);
        stats.put("activeEmergencyAlerts", activeAlerts);
        stats.put("totalLodgedCases", reports.size());
        stats.put("stationUnassigned", stationUnassigned);
        stats.put("myActiveCases", myActiveCases);
        stats.put("officerStation", user.getStationOrThana());
        stats.put("stationKeyword", thanaKeyword);
        return mapOf("success", true, "stats", stats);
    }

    @GetMapping("/reports")
    public Map<String, Object> getReports(
            @RequestParam(defaultValue = "station") String scope,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String thana,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false, name = "crimeType") String crimeType) {
        User user = policeUser();
        String thanaKeyword = jurisdictionService.extractThanaKeyword(user.getStationOrThana());

        List<CrimeReport> reports = crimeReportRepository.findAll().stream()
                .filter(report -> reportMatchesScope(user, report, scope, thanaKeyword))
                .filter(report -> matchesStatus(report, status))
                .filter(report -> filterContains(report.getDistrict(), district))
                .filter(report -> filterContains(report.getThana(), thana))
                .filter(report -> isAllFilter(severity) || equalsIgnoreCase(report.getSeverity(), severity))
                .filter(report -> isAllFilter(crimeType) || equalsValue(report.getCrimeType(), crimeType))
                .sorted(Comparator.comparing(CrimeReport::getSubmittedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        if ("POLICE".equals(user.getRole())) {
            reports = reports.stream()
                    .filter(report -> jurisdictionService.isSameThana(
                            user.getStationOrThana(), report.getThana())
                            || user.getId().equals(report.getAssignedOfficerId()))
                    .toList();
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("reports", reports);
        response.put("officerStation", user.getStationOrThana());
        response.put("stationKeyword", thanaKeyword);
        response.put("scope", scope);
        return response;
    }

    @PostMapping("/reports/{reportId}/verify")
    public ResponseEntity<Map<String, Object>> verifyReport(
            @PathVariable String reportId,
            @RequestBody(required = false) Map<String, Object> body) {
        User user = policeUser();
        Map<String, Object> data = body == null ? Map.of() : body;
        String action = stringValue(data.get("action"));
        String notes = stringValue(data.get("notes"));
        CrimeReport report = crimeReportRepository.findById(reportId).orElse(null);
        if (report == null) {
            return error(HttpStatus.NOT_FOUND, "Crime report not found.");
        }
        if (isPolice(user) && !canAccessReport(user, report)) {
            return error(HttpStatus.FORBIDDEN, "Access Denied: Officer at " + user.getStationOrThana()
                    + " cannot verify cases outside their jurisdiction (" + report.getThana() + ").");
        }

        boolean verified = "VERIFY".equals(action);
        String newStatus = verified ? "VERIFIED" : "REJECTED";
        String verificationNotes = notBlank(notes) ? notes
                : verified ? "Verified by reviewing officer."
                : "Rejected due to insufficient corroborating evidence.";
        report.setStatus(newStatus);
        report.setVerificationNotes(verificationNotes);
        report.setVerifiedByOfficerId(user.getId());
        appendInvestigationUpdate(report, user, newStatus, verificationNotes);
        crimeReportRepository.save(report);

        notificationService.createCaseNotification(
                report.getReporterId(),
                "Case Update: " + report.getCaseId(),
                verified
                        ? "Your crime report \"" + report.getTitle()
                                + "\" has been formally VERIFIED by " + user.getFullName()
                                + ". An investigation team has been assigned."
                        : "Your crime report \"" + report.getTitle()
                                + "\" was reviewed and marked as REJECTED. Reason: " + verificationNotes,
                report.getId());
        auditService.log(
                user.getId(), user.getFullName(), user.getRole(),
                verified ? "VERIFY_CRIME_REPORT" : "REJECT_CRIME_REPORT",
                report.getCaseId(),
                "Officer updated case status to [" + newStatus + "]. Notes: "
                        + (notBlank(notes) ? notes : "N/A"),
                verified ? "SUCCESS" : "FAILED",
                report.getId(),
                request.getRemoteAddr());

        return ResponseEntity.ok(mapOf(
                "success", true,
                "report", report,
                "message", "Report successfully " + (verified ? "verified" : "rejected") + "."));
    }

    @PostMapping("/reports/{reportId}/status")
    public ResponseEntity<Map<String, Object>> updateInvestigationStatus(
            @PathVariable String reportId,
            @RequestBody(required = false) Map<String, Object> body) {
        User user = policeUser();
        Map<String, Object> data = body == null ? Map.of() : body;
        String status = stringValue(data.get("status"));
        String officerId = stringValue(data.get("assignedOfficerId"));
        String officerName = stringValue(data.get("assignedOfficerName"));
        String officerBadge = stringValue(data.get("assignedOfficerBadge"));
        String officerStation = stringValue(data.get("assignedOfficerStation"));
        String note = stringValue(data.get("note"));
        CrimeReport report = crimeReportRepository.findById(reportId).orElse(null);
        if (report == null) {
            return error(HttpStatus.NOT_FOUND, "Crime report not found.");
        }
        if (isPolice(user) && !canAccessReport(user, report)) {
            return error(HttpStatus.FORBIDDEN, "Access Denied: Officer at " + user.getStationOrThana()
                    + " cannot modify cases outside their jurisdiction (" + report.getThana() + ").");
        }

        if (notBlank(status)) report.setStatus(status);
        if (notBlank(officerId)) report.setAssignedOfficerId(officerId);
        if (notBlank(officerName)) report.setAssignedOfficerName(officerName);
        if (notBlank(officerBadge)) report.setAssignedOfficerBadge(officerBadge);
        if (notBlank(officerStation)) report.setAssignedOfficerStation(officerStation);
        appendInvestigationUpdate(report, user, report.getStatus(),
                notBlank(note) ? note : "Status updated to " + report.getStatus());
        crimeReportRepository.save(report);

        notificationService.createCaseNotification(
                report.getReporterId(),
                "Investigation Update: " + report.getCaseId(),
                "Case Status updated to " + report.getStatus() + ". Note: "
                        + (notBlank(note) ? note : "Investigation progressing."),
                report.getId());
        sendCaseUpdateEmail(
                report, note,
                notBlank(user.getStationOrThana()) ? user.getStationOrThana() : report.getThana(),
                user.getFullName(),
                report.getStatus());
        auditService.log(
                user.getId(), user.getFullName(), user.getRole(),
                "UPDATE_INVESTIGATION_STATUS", report.getCaseId(),
                "Case status updated to [" + report.getStatus() + "], assigned officer: ["
                        + (notBlank(report.getAssignedOfficerName()) ? report.getAssignedOfficerName() : "N/A")
                        + "].",
                "SUCCESS", report.getId(), request.getRemoteAddr());
        return ResponseEntity.ok(mapOf("success", true, "report", report));
    }

    @PostMapping("/reports/{reportId}/assign")
    public ResponseEntity<Map<String, Object>> assignOrClaimReport(
            @PathVariable String reportId,
            @RequestBody(required = false) Map<String, Object> body) {
        User user = policeUser();
        Map<String, Object> data = body == null ? Map.of() : body;
        String requestedOfficerId = stringValue(data.get("officerId"));
        String note = stringValue(data.get("note"));
        CrimeReport report = crimeReportRepository.findById(reportId).orElse(null);
        if (report == null) {
            return error(HttpStatus.NOT_FOUND, "Crime report not found.");
        }
        if (isPolice(user) && !canAccessReport(user, report)) {
            return error(HttpStatus.FORBIDDEN, "Access Denied: Officer at " + user.getStationOrThana()
                    + " cannot claim or assign cases outside their jurisdiction (" + report.getThana() + ").");
        }

        User targetOfficer;
        if (notBlank(requestedOfficerId) && !requestedOfficerId.equals(user.getId())) {
            targetOfficer = userRepository.findById(requestedOfficerId)
                    .filter(candidate -> "POLICE".equals(candidate.getRole()))
                    .orElse(null);
            if (targetOfficer == null) {
                return error(HttpStatus.NOT_FOUND, "Target police officer not found.");
            }
            List<User> policeOfficers = userRepository.findAll().stream()
                    .filter(candidate -> "POLICE".equals(candidate.getRole()))
                    .toList();
            List<User> sameThanaOfficers =
                    jurisdictionService.findOfficersForStation(policeOfficers, report.getThana());
            if (sameThanaOfficers.stream().noneMatch(candidate ->
                    targetOfficer.getId().equals(candidate.getId()))) {
                return error(HttpStatus.BAD_REQUEST,
                        "Cases can only be assigned to an officer in the same Thana.");
            }
        } else {
            targetOfficer = user;
        }

        report.setAssignedOfficerId(targetOfficer.getId());
        report.setAssignedOfficerName(targetOfficer.getFullName());
        report.setAssignedOfficerBadge(
                notBlank(targetOfficer.getBadgeNumber()) ? targetOfficer.getBadgeNumber() : "POLICE");
        report.setAssignedOfficerStation(targetOfficer.getStationOrThana());
        if (oneOf(report.getStatus(), "SUBMITTED", "VERIFIED", "OFFICER_ASSIGNED")) {
            report.setStatus("INVESTIGATION");
        }
        boolean selfClaim = targetOfficer.getId().equals(user.getId());
        String logAction = selfClaim ? "CLAIM_INVESTIGATION" : "ASSIGN_INVESTIGATION";
        String updateNote = notBlank(note) ? note
                : selfClaim
                        ? "Investigation claimed by " + targetOfficer.getFullName() + " ("
                                + (notBlank(targetOfficer.getBadgeNumber())
                                        ? targetOfficer.getBadgeNumber() : "Officer") + ")."
                        : "Assigned to " + targetOfficer.getFullName() + " ("
                                + (notBlank(targetOfficer.getBadgeNumber())
                                        ? targetOfficer.getBadgeNumber() : "Officer")
                                + ") by " + user.getFullName() + ".";
        appendInvestigationUpdate(report, user, report.getStatus(), updateNote);
        crimeReportRepository.save(report);

        notificationService.createCaseNotification(
                report.getReporterId(),
                "Investigator Assigned: " + report.getCaseId(),
                targetOfficer.getFullName() + " (Badge #"
                        + (notBlank(targetOfficer.getBadgeNumber()) ? targetOfficer.getBadgeNumber() : "N/A")
                        + ", " + targetOfficer.getStationOrThana()
                        + ") has been assigned to investigate your report.",
                report.getId());
        notificationService.createCaseNotification(
                targetOfficer.getId(),
                "Case " + (selfClaim ? "Accepted" : "Reassigned") + ": " + report.getCaseId(),
                "Case \"" + report.getTitle() + "\" from the " + report.getThana()
                        + " shared queue is now assigned to you by " + user.getFullName() + ".",
                report.getId());
        String designation = notBlank(targetOfficer.getDesignation())
                ? targetOfficer.getDesignation() : "Investigating Officer";
        sendCaseUpdateEmail(
                report, note,
                notBlank(targetOfficer.getStationOrThana())
                        ? targetOfficer.getStationOrThana() : report.getThana(),
                targetOfficer.getFullName() + " (" + designation + ", Badge #"
                        + (notBlank(targetOfficer.getBadgeNumber()) ? targetOfficer.getBadgeNumber() : "N/A") + ")",
                "INVESTIGATION");
        auditService.log(
                user.getId(), user.getFullName(), user.getRole(), logAction, report.getCaseId(),
                "Case assigned to [" + targetOfficer.getFullName() + "] (ID: "
                        + targetOfficer.getId() + ").",
                "SUCCESS", report.getId(), request.getRemoteAddr());

        return ResponseEntity.ok(mapOf(
                "success", true,
                "message", "Case successfully " + (selfClaim ? "claimed" : "assigned")
                        + " to " + targetOfficer.getFullName() + ".",
                "report", report));
    }

    @GetMapping("/officers")
    public Map<String, Object> getPoliceOfficers(@RequestParam(required = false) String station) {
        policeUser();
        String cleanKeyword = notBlank(station) && !"ALL".equals(station)
                ? jurisdictionService.extractThanaKeyword(station) : "";
        List<Map<String, Object>> officers = userRepository.findAll().stream()
                .filter(officer -> "POLICE".equals(officer.getRole()))
                .filter(officer -> isBlank(cleanKeyword)
                        || containsIgnoreCase(officer.getStationOrThana(), cleanKeyword)
                        || equalsIgnoreCase(officer.getStationOrThana(), cleanKeyword))
                .map(officer -> mapOf(
                        "id", officer.getId(),
                        "fullName", officer.getFullName(),
                        "badgeNumber", officer.getBadgeNumber(),
                        "designation", officer.getDesignation(),
                        "stationOrThana", officer.getStationOrThana(),
                        "email", officer.getEmail(),
                        "phone", officer.getPhone()))
                .toList();
        return mapOf("success", true, "officers", officers);
    }

    @GetMapping("/heatmap")
    public Map<String, Object> getCrimeHeatmap() {
        User user = policeUser();
        String thanaKeyword = "";
        if (isPolice(user)) {
            thanaKeyword = jurisdictionService.extractThanaKeyword(user.getStationOrThana());
        }
        final String stationKeyword = thanaKeyword;
        List<CrimeReport> reports = crimeReportRepository.findAll().stream()
                .filter(report -> report.getStatus() != null
                        && !oneOf(report.getStatus(), "SUBMITTED", "REJECTED"))
                .filter(report -> !isPolice(user) || isBlank(stationKeyword)
                        || isInStationScope(user, report, stationKeyword))
                .toList();

        List<Map<String, Object>> incidents = new ArrayList<>();
        Map<String, List<CrimeReport>> reportsByLocation = new LinkedHashMap<>();
        for (CrimeReport report : reports) {
            double intensity = "CRITICAL".equals(report.getSeverity()) ? 1.0
                    : "HIGH".equals(report.getSeverity()) ? 0.75
                    : "MEDIUM".equals(report.getSeverity()) ? 0.5 : 0.25;
            GeocodingService.Coordinates coordinates = geocodingService.resolveCoordinates(
                    report.getLocationName(), report.getThana(), report.getDistrict(),
                    report.getLatitude(), report.getLongitude());
            incidents.add(mapOf(
                    "id", report.getId(),
                    "caseId", report.getCaseId(),
                    "title", report.getTitle(),
                    "crimeType", report.getCrimeType(),
                    "severity", report.getSeverity(),
                    "locationName", report.getLocationName(),
                    "district", report.getDistrict(),
                    "thana", report.getThana(),
                    "latitude", coordinates.latitude(),
                    "longitude", coordinates.longitude(),
                    "occurredAt", report.getOccurredAt(),
                    "verifiedAt", report.getSubmittedAt(),
                    "intensity", intensity,
                    "timeCategory", categorizeTimeOfDay(
                            report.getOccurredAt() == null ? report.getSubmittedAt() : report.getOccurredAt())));
            String location = report.getLocationName() == null ? "" : report.getLocationName().trim();
            if (!location.isEmpty()) {
                reportsByLocation.computeIfAbsent(location, ignored -> new ArrayList<>()).add(report);
            }
        }

        List<Map<String, Object>> anomalies = new ArrayList<>();
        for (Map.Entry<String, List<CrimeReport>> entry : reportsByLocation.entrySet()) {
            List<CrimeReport> matchingReports = entry.getValue();
            if (matchingReports.size() < 2) continue;
            CrimeReport representative = matchingReports.get(0);
            String severity = matchingReports.stream()
                    .anyMatch(report -> "CRITICAL".equals(report.getSeverity())) ? "CRITICAL" : "HIGH";
            String crimeType = representative.getCrimeType() == null
                    ? "THEFT_ROBBERY" : representative.getCrimeType();
            String district = notBlank(representative.getDistrict())
                    ? representative.getDistrict() : "Mymensingh";
            String thana = notBlank(representative.getThana()) ? representative.getThana() : "Fulbaria";
            GeocodingService.Coordinates coordinates = geocodingService.resolveCoordinates(
                    entry.getKey(), thana, district,
                    representative.getLatitude(), representative.getLongitude());
            anomalies.add(mapOf(
                    "locationName", entry.getKey(),
                    "incidentCount", matchingReports.size(),
                    "severity", severity,
                    "primaryCrime", crimeType,
                    "district", district,
                    "thana", thana,
                    "latitude", coordinates.latitude(),
                    "longitude", coordinates.longitude(),
                    "message", "Cluster Alert: " + matchingReports.size() + " verified "
                            + crimeType.replace('_', ' ') + " incidents clustered around " + entry.getKey() + "."));
        }

        List<OperationalDirective> directives = directiveRepository.findAll().stream()
                .filter(directive -> !"COMPLETED".equals(directive.getStatus()))
                .filter(directive -> !isPolice(user) || isBlank(stationKeyword)
                        || containsIgnoreCase(directive.getTargetThana(), stationKeyword))
                .sorted(Comparator.comparing(OperationalDirective::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return mapOf(
                "success", true,
                "totalVerifiedIncidents", incidents.size(),
                "incidents", incidents,
                "aiForecastZones", directives,
                "hotspotAnomalies", anomalies);
    }

    @PostMapping("/heatmap/action")
    public ResponseEntity<Map<String, Object>> takeHeatmapAction(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = policeUser();
        Map<String, Object> data = body == null ? Map.of() : body;
        String actionType = stringValue(data.get("actionType"));
        String directiveId = stringValue(data.get("directiveId"));
        String locationName = stringValue(data.get("locationName"));
        Object latitude = data.get("latitude");
        Object longitude = data.get("longitude");
        String notes = data.containsKey("notes") ? stringValue(data.get("notes")) : "";

        if ("ACKNOWLEDGE_DIRECTIVE".equals(actionType)) {
            if (!truthy(data.get("directiveId"))) {
                return error(HttpStatus.BAD_REQUEST, "directiveId is required to acknowledge a directive.");
            }
            OperationalDirective directive = directiveRepository.findById(directiveId).orElse(null);
            if (directive == null) {
                return error(HttpStatus.NOT_FOUND, "Directive not found.");
            }
            directive.setStatus("DEPLOYED");
            directive.setAcknowledgedBy(
                    (notBlank(user.getDesignation()) ? user.getDesignation() : "Officer")
                            + " " + user.getFullName() + " (" + user.getStationOrThana() + ")");
            directive.setAcknowledgedAt(ModelNormalizers.utcNowIso());
            directiveRepository.save(directive);
            auditService.log(
                    user.getId(), user.getFullName(), user.getRole(),
                    "DEPLOY_DIRECTIVE_PATROL", directive.getDirectiveCode(),
                    "Officer deployed patrol teams in response to HQ Directive ("
                            + directive.getDirectiveCode() + ").",
                    "SUCCESS", null, request.getRemoteAddr());
            return ResponseEntity.ok(mapOf(
                    "success", true,
                    "message", "Operational directive (" + directive.getDirectiveCode()
                            + ") acknowledged and patrol deployment confirmed.",
                    "directive", directive));
        }

        if ("DISPATCH_PATROL".equals(actionType)) {
            auditService.log(
                    user.getId(), user.getFullName(), user.getRole(),
                    "HEATMAP_PATROL_DISPATCH",
                    notBlank(locationName) ? locationName : "Hotspot",
                    "Officer " + user.getFullName() + " dispatched a mobile patrol unit to "
                            + locationName + " (Lat: " + latitude + ", Lng: " + longitude
                            + "). Notes: " + notes,
                    "SUCCESS", null, request.getRemoteAddr());
            return ResponseEntity.ok(mapOf(
                    "success", true,
                    "message", "Mobile patrol unit dispatched to "
                            + (notBlank(locationName) ? locationName : "target coordinates") + ".",
                    "dispatchReference", "DISP-" + System.currentTimeMillis()));
        }

        if ("SET_CHECKPOST".equals(actionType)) {
            auditService.log(
                    user.getId(), user.getFullName(), user.getRole(),
                    "ESTABLISH_TACTICAL_CHECKPOST",
                    notBlank(locationName) ? locationName : "Tactical Node",
                    "Static security checkpoint established at " + locationName + " by "
                            + user.getFullName() + ".",
                    "SUCCESS", null, request.getRemoteAddr());
            return ResponseEntity.ok(mapOf(
                    "success", true,
                    "message", "Static security checkpost established at "
                            + (notBlank(locationName) ? locationName : "coordinates") + ".",
                    "checkpostReference", "CHK-" + System.currentTimeMillis()));
        }
        return error(HttpStatus.BAD_REQUEST, "Unknown actionType: " + actionType);
    }

    @GetMapping("/emergency-alerts")
    public Map<String, Object> getPoliceEmergencyAlerts() {
        policeUser();
        List<EmergencyAlert> alerts = emergencyAlertRepository.findAll().stream()
                .sorted(Comparator.comparing(EmergencyAlert::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return mapOf("success", true, "alerts", alerts);
    }

    @PostMapping("/emergency-alerts")
    public ResponseEntity<Map<String, Object>> createEmergencyAlert(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = policeUser();
        Map<String, Object> data = body == null ? Map.of() : body;
        String emergencyType = stringValue(data.get("emergencyType"));
        String title = stringValue(data.get("title"));
        String message = stringValue(data.get("message"));
        String affectedArea = stringValue(data.get("affectedArea"));
        String district = data.containsKey("district") ? stringValue(data.get("district")) : "Dhaka";
        String severity = data.containsKey("severity") ? stringValue(data.get("severity")) : "HIGH";
        String startTime = stringValue(data.get("startTime"));
        String expirationTime = stringValue(data.get("expirationTime"));
        if (!truthy(data.get("emergencyType")) || !truthy(data.get("title"))
                || !truthy(data.get("message")) || !truthy(data.get("affectedArea"))
                || !truthy(data.get("expirationTime"))) {
            return error(HttpStatus.BAD_REQUEST, "Missing mandatory emergency alert fields.");
        }

        String now = ModelNormalizers.utcNowIso();
        String alertId = "alert-" + System.currentTimeMillis();
        String districtCode = (notBlank(district) ? district : "NAT")
                .substring(0, Math.min(3, (notBlank(district) ? district : "NAT").length()))
                .toUpperCase(Locale.ROOT);
        String typeCode = emergencyType.substring(0, Math.min(4, emergencyType.length()))
                .toUpperCase(Locale.ROOT);
        String alertCode = "ALERT-" + districtCode + "-" + typeCode + "-"
                + ThreadLocalRandom.current().nextInt(100, 1000);

        EmergencyAlert alert = new EmergencyAlert();
        alert.setId(alertId);
        alert.setAlertCode(alertCode);
        alert.setEmergencyType(emergencyType);
        alert.setTitle(title.trim());
        alert.setMessage(message.trim());
        alert.setAffectedArea(affectedArea.trim());
        alert.setDistrict(district);
        alert.setLatitude(data.get("latitude") == null ? 23.8103 : doubleValue(data.get("latitude")));
        alert.setLongitude(data.get("longitude") == null ? 90.4125 : doubleValue(data.get("longitude")));
        alert.setRadiusKm(data.get("radiusKm") == null ? 5.0 : doubleValue(data.get("radiusKm")));
        alert.setSeverity(severity);
        alert.setIssuedByOfficerId(user.getId());
        alert.setIssuedByOfficerName(user.getFullName());
        alert.setIssuedByStation(notBlank(user.getStationOrThana())
                ? user.getStationOrThana()
                : notBlank(user.getDepartment()) ? user.getDepartment() : "DMP Central Operations");
        alert.setStartTime(notBlank(startTime) ? startTime : now);
        alert.setExpirationTime(expirationTime);
        alert.setIsActive(true);
        alert.setCreatedAt(now);
        alert = emergencyAlertRepository.save(alert);
        notificationService.broadcastEmergencyAlert(alert.getTitle(), alert.getMessage(), alert.getId());
        auditService.log(
                user.getId(), user.getFullName(), user.getRole(),
                "PUBLISH_TEMPORARY_EMERGENCY_ALERT", alertCode,
                "Emergency Alert [" + emergencyType + "] published for [" + affectedArea
                        + "]. Valid until: " + alert.getExpirationTime() + ".",
                "SUCCESS", alertId, request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapOf(
                "success", true,
                "alert", alert,
                "message", "Emergency alert successfully published and broadcasted to affected zone."));
    }

    @PostMapping("/emergency-alerts/{alertId}/toggle-active")
    public ResponseEntity<Map<String, Object>> toggleAlertActive(@PathVariable String alertId) {
        User user = policeUser();
        EmergencyAlert alert = emergencyAlertRepository.findById(alertId).orElse(null);
        if (alert == null) {
            return error(HttpStatus.NOT_FOUND, "Emergency alert not found.");
        }
        alert.setIsActive(!Boolean.TRUE.equals(alert.getIsActive()));
        emergencyAlertRepository.save(alert);
        boolean active = Boolean.TRUE.equals(alert.getIsActive());
        auditService.log(
                user.getId(), user.getFullName(), user.getRole(),
                active ? "REACTIVATE_EMERGENCY_ALERT" : "DEACTIVATE_EMERGENCY_ALERT",
                alert.getAlertCode(),
                "Alert status toggled to [" + (active ? "ACTIVE" : "INACTIVE") + "].",
                "SUCCESS", alert.getId(), request.getRemoteAddr());
        return ResponseEntity.ok(mapOf("success", true, "alert", alert));
    }

    @GetMapping("/sos")
    public Map<String, Object> getPoliceSosList(@RequestParam(defaultValue = "all") String scope) {
        User user = policeUser();
        List<SOSRequest> allSos = sosRequestRepository.findAll().stream()
                .sorted(Comparator.comparing(SOSRequest::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        boolean changed = false;
        for (SOSRequest sos : allSos) {
            String location = lower(sos.getLocationName());
            if (location.contains("dhanmondi")
                    && (isBlank(sos.getAssignedStation())
                    || !lower(sos.getAssignedStation()).contains("dhanmondi"))) {
                sos.setAssignedStation("Dhanmondi Police Station, Dhaka");
                sos.setAssignedUnit("Awaiting Dispatch (Dhanmondi Station)");
                changed = true;
            }
        }
        if (changed) {
            sosRequestRepository.saveAll(allSos);
        }

        List<SOSRequest> requests = allSos;
        if (isPolice(user) && "station".equals(scope)) {
            List<User> users = userRepository.findAll();
            requests = allSos.stream()
                    .filter(sos -> jurisdictionService.isSosInPoliceJurisdiction(
                            user.getStationOrThana(), sos, users))
                    .toList();
        }
        return mapOf("success", true, "sosRequests", requests);
    }

    @PostMapping("/sos/{sosId}/respond")
    public ResponseEntity<Map<String, Object>> respondToSos(
            @PathVariable String sosId,
            @RequestBody(required = false) Map<String, Object> body) {
        User user = policeUser();
        Map<String, Object> data = body == null ? Map.of() : body;
        String status = data.containsKey("status") ? stringValue(data.get("status")) : "RESPONDING";
        String assignedUnit = stringValue(data.get("assignedUnit"));
        String notes = stringValue(data.get("notes"));
        SOSRequest sos = sosRequestRepository.findById(sosId).orElse(null);
        if (sos == null) {
            return error(HttpStatus.NOT_FOUND, "SOS request not found.");
        }
        if (isPolice(user) && !jurisdictionService.isSosInPoliceJurisdiction(
                user.getStationOrThana(), sos, userRepository.findAll())) {
            return error(HttpStatus.FORBIDDEN,
                    "Permission Denied: This distress beacon is outside your station's coverage jurisdiction. "
                            + "Only the assigned police station can dispatch units or resolve this SOS.");
        }

        sos.setStatus(status);
        sos.setRespondedAt(ModelNormalizers.utcNowIso());
        if (notBlank(assignedUnit)) sos.setAssignedUnit(assignedUnit);
        if (notBlank(notes)) sos.setNotes(notes);
        sosRequestRepository.save(sos);
        notificationService.createSosNotification(
                sos.getCitizenId(),
                "🚨 SOS Status: " + (sos.getStatus() == null ? "" : sos.getStatus().replace('_', ' ')),
                "Police Dispatch update: "
                        + (notBlank(assignedUnit) ? "Unit [" + assignedUnit + "] assigned. " : "")
                        + (notBlank(notes) ? notes : "Police units are responding to your location."),
                sos.getId());
        auditService.log(
                user.getId(), user.getFullName(), user.getRole(),
                "RESPOND_SOS_ALERT", "SOS_DISPATCH",
                "Officer responded to citizen SOS. Assigned Unit: ["
                        + (notBlank(assignedUnit) ? assignedUnit : "N/A") + "], Status: ["
                        + sos.getStatus() + "].",
                "SUCCESS", sos.getId(), request.getRemoteAddr());
        return ResponseEntity.ok(mapOf("success", true, "sos", sos));
    }

    private User policeUser() {
        return authContext.requireRoles(ALLOWED_ROLES);
    }

    private boolean canAccessReport(User user, CrimeReport report) {
        return jurisdictionService.isSameThana(user.getStationOrThana(), report.getThana())
                || user.getId().equals(report.getAssignedOfficerId());
    }

    private boolean reportMatchesScope(User user, CrimeReport report, String scope, String thanaKeyword) {
        boolean unassigned = isBlank(report.getAssignedOfficerId()) || isBlank(report.getAssignedOfficerName());
        if (isPolice(user)) {
            if ("my_cases".equals(scope)) {
                return user.getId().equals(report.getAssignedOfficerId())
                        || containsIgnoreCase(report.getAssignedOfficerName(), user.getFullName());
            }
            if ("unassigned".equals(scope)) {
                return isInStationScope(user, report, thanaKeyword) && unassigned;
            }
            return isInStationScope(user, report, thanaKeyword);
        }
        if ("my_cases".equals(scope)) {
            return user.getId().equals(report.getAssignedOfficerId());
        }
        if ("unassigned".equals(scope)) {
            return unassigned;
        }
        if ("station".equals(scope) && !isBlank(thanaKeyword)) {
            return containsIgnoreCase(report.getThana(), thanaKeyword);
        }
        return true;
    }

    private boolean isInStationScope(User user, CrimeReport report, String thanaKeyword) {
        if (isBlank(thanaKeyword)) {
            return user.getId().equals(report.getAssignedOfficerId());
        }
        return containsIgnoreCase(report.getThana(), thanaKeyword)
                || user.getId().equals(report.getAssignedOfficerId())
                || containsIgnoreCase(report.getAssignedOfficerStation(), thanaKeyword);
    }

    private static boolean matchesStatus(CrimeReport report, String status) {
        if (isAllFilter(status)) return true;
        if ("SUBMITTED".equals(status)) {
            return oneOf(report.getStatus(), "SUBMITTED", "OFFICER_ASSIGNED");
        }
        return status.equals(report.getStatus());
    }

    private void appendInvestigationUpdate(CrimeReport report, User user, String status, String note) {
        JsonNode existing = report.getInvestigationUpdates();
        ArrayNode updates = existing instanceof ArrayNode array ? array : objectMapper.createArrayNode();
        ObjectNode update = objectMapper.createObjectNode();
        update.put("id", "inv-" + System.currentTimeMillis());
        update.put("timestamp", ModelNormalizers.utcNowIso());
        update.put("officerName", user.getFullName() + " ("
                + (notBlank(user.getBadgeNumber()) ? user.getBadgeNumber() : "Officer") + ")");
        if (status == null) update.putNull("status");
        else update.put("status", status);
        if (note == null) update.putNull("note");
        else update.put("note", note);
        updates.add(update);
        report.setInvestigationUpdates(updates);
    }

    private void sendCaseUpdateEmail(
            CrimeReport report, String note, String station, String officerName, String status) {
        try {
            User reporter = userRepository.findById(report.getReporterId()).orElse(null);
            if (reporter != null && notBlank(reporter.getEmail()) && reporter.getEmail().contains("@")) {
                emailService.sendCaseStatusUpdate(
                        reporter.getEmail(),
                        reporter.getFullName(),
                        report.getCaseId(),
                        report.getTitle(),
                        status,
                        officerName,
                        station,
                        notBlank(note) ? note : "Case status updated to " + report.getStatus() + ".");
            }
        } catch (RuntimeException ignored) {
            // Email delivery is best-effort, as in the Flask route.
        }
    }

    private static String categorizeTimeOfDay(String timestamp) {
        if (isBlank(timestamp)) return "EVENING";
        try {
            Matcher match = TIME_HOUR.matcher(timestamp);
            int hour = match.find() ? Integer.parseInt(match.group(1)) : 19;
            if (hour >= 6 && hour < 12) return "MORNING";
            if (hour >= 12 && hour < 17) return "AFTERNOON";
            if (hour >= 17 && hour < 22) return "EVENING";
            return "NIGHT";
        } catch (RuntimeException ignored) {
            return "EVENING";
        }
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(mapOf("error", message));
    }

    private static Map<String, Object> mapOf(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static boolean filterContains(String value, String filter) {
        return isAllFilter(filter) || containsIgnoreCase(value, filter);
    }

    private static boolean isAllFilter(String value) {
        return isBlank(value) || "ALL".equals(value);
    }

    private static boolean containsIgnoreCase(String value, String needle) {
        return value != null && needle != null
                && value.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT));
    }

    private static boolean equalsIgnoreCase(String left, String right) {
        return left != null && right != null && left.equalsIgnoreCase(right);
    }

    private static boolean equalsValue(String left, String right) {
        return left != null && left.equals(right);
    }

    private static boolean oneOf(String value, String... options) {
        if (value == null) return false;
        for (String option : options) {
            if (option.equals(value)) return true;
        }
        return false;
    }

    private static boolean truthy(Object value) {
        if (value == null) return false;
        if (value instanceof Boolean bool) return bool;
        if (value instanceof Number number) return number.doubleValue() != 0.0;
        if (value instanceof String text) return !text.isEmpty();
        return true;
    }

    private static boolean isPolice(User user) {
        return "POLICE".equals(user.getRole());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String stringValue(Object value) {
        return value == null ? null : value.toString();
    }

    private static double doubleValue(Object value) {
        if (value instanceof Number number) return number.doubleValue();
        return Double.parseDouble(value.toString());
    }
}
