package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.CaseMessage;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.EmergencyAlert;
import bd.sentinelx.persistence.entity.NotificationItem;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.persistence.repository.AuditLogRepository;
import bd.sentinelx.persistence.repository.CaseMessageRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.EmergencyAlertRepository;
import bd.sentinelx.persistence.repository.NotificationItemRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.web.ApiException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application operations exposed by the Flask admin blueprint.
 */
@Service
public class AdminOperationsService {

    private static final String[] TEMP_PASSWORD_CHARACTERS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".split("");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final CrimeReportRepository crimeReportRepository;
    private final ConsumerComplaintRepository complaintRepository;
    private final EmergencyAlertRepository alertRepository;
    private final SOSRequestRepository sosRepository;
    private final AuditLogRepository auditLogRepository;
    private final CaseMessageRepository caseMessageRepository;
    private final NotificationItemRepository notificationRepository;
    private final AuditService auditService;
    private final EmailService emailService;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(8);
    private final String porichoyApiKey;
    private final int jwtExpirationHours;
    private final long serverStartedAtMillis = System.currentTimeMillis();

    public AdminOperationsService(
            UserRepository userRepository,
            CrimeReportRepository crimeReportRepository,
            ConsumerComplaintRepository complaintRepository,
            EmergencyAlertRepository alertRepository,
            SOSRequestRepository sosRepository,
            AuditLogRepository auditLogRepository,
            CaseMessageRepository caseMessageRepository,
            NotificationItemRepository notificationRepository,
            AuditService auditService,
            EmailService emailService,
            @Value("${app.nid.api-key:}") String porichoyApiKey,
            @Value("${app.jwt.expiration-hours:24}") int jwtExpirationHours) {
        this.userRepository = userRepository;
        this.crimeReportRepository = crimeReportRepository;
        this.complaintRepository = complaintRepository;
        this.alertRepository = alertRepository;
        this.sosRepository = sosRepository;
        this.auditLogRepository = auditLogRepository;
        this.caseMessageRepository = caseMessageRepository;
        this.notificationRepository = notificationRepository;
        this.auditService = auditService;
        this.emailService = emailService;
        this.porichoyApiKey = porichoyApiKey;
        this.jwtExpirationHours = jwtExpirationHours;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> systemOverview() {
        Map<String, Long> usersByRole = new LinkedHashMap<>();
        for (String role : List.of("CITIZEN", "POLICE", "CONSUMER_RIGHTS", "ADMIN")) {
            usersByRole.put(role, userRepository.findAll().stream()
                    .filter(user -> role.equals(user.getRole())).count());
        }

        List<CrimeReport> reports = crimeReportRepository.findAll();
        long verifiedCrimes = reports.stream()
                .filter(report -> report.getStatus() != null
                        && !Set.of("SUBMITTED", "REJECTED").contains(report.getStatus()))
                .count();
        Map<String, Object> security = new LinkedHashMap<>();
        security.put("encryptionEngine", "End-to-End Cryptographic Protection (Active)");
        security.put("porichoyGateway", "NATIONAL_KYC_GATEWAY_ACTIVE");
        security.put("aiPredictionEngine", "ONLINE (Spatial-Temporal Risk Analytics)");
        security.put("uptimeSeconds", Math.max(0, (System.currentTimeMillis() - serverStartedAtMillis) / 1000));
        security.put("databaseType", "National Relational Data Cluster (Active)");
        security.put("totalAuditLogs", auditLogRepository.count());
        security.put("unauthorizedAttemptsBlocked", auditLogRepository.findAll().stream()
                .filter(log -> "DENIED".equals(log.getStatus())).count());

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalUsers", userRepository.count());
        stats.put("usersByRole", usersByRole);
        stats.put("totalCrimesLodged", reports.size());
        stats.put("verifiedCrimes", verifiedCrimes);
        stats.put("totalConsumerComplaints", complaintRepository.count());
        stats.put("totalEmergencyAlertsIssued", alertRepository.count());
        stats.put("totalSOSRequests", sosRepository.count());
        stats.put("securityStatus", security);
        return Map.of("success", true, "stats", stats);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> users() {
        return Map.of("success", true, "users", userRepository.findAll());
    }

    @Transactional
    public Map<String, Object> deleteUser(String userId, User admin, String ipAddress) {
        if (userId.equals(admin.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You cannot delete your own account.");
        }
        User target = userRepository.findById(userId).orElse(null);
        if (target == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "User not found.");
        }
        if ("ADMIN".equals(target.getRole())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin accounts cannot be deleted from the directory.");
        }

        String deletedName = target.getFullName();
        Set<String> ownedCaseIds = new java.util.HashSet<>();
        crimeReportRepository.findAll().stream()
                .filter(report -> userId.equals(report.getReporterId()))
                .forEach(report -> {
                    if (report.getCaseId() != null) ownedCaseIds.add(report.getCaseId());
                    if (report.getId() != null) ownedCaseIds.add(report.getId());
                });
        complaintRepository.findAll().stream()
                .filter(complaint -> userId.equals(complaint.getComplainantId()))
                .forEach(complaint -> {
                    if (complaint.getTrackingNumber() != null) ownedCaseIds.add(complaint.getTrackingNumber());
                    if (complaint.getId() != null) ownedCaseIds.add(complaint.getId());
                });

        List<CaseMessage> messagesToDelete = caseMessageRepository.findAll().stream()
                .filter(message -> userId.equals(message.getSenderId()) || ownedCaseIds.contains(message.getCaseId()))
                .toList();
        caseMessageRepository.deleteAllInBatch(messagesToDelete);

        List<CrimeReport> reportsToDelete = crimeReportRepository.findAll().stream()
                .filter(report -> userId.equals(report.getReporterId())).toList();
        List<CrimeReport> remainingReports = crimeReportRepository.findAll().stream()
                .filter(report -> !userId.equals(report.getReporterId())).toList();
        remainingReports.forEach(report -> {
            if (userId.equals(report.getAssignedOfficerId())) {
                report.setAssignedOfficerId(null);
                report.setAssignedOfficerName(null);
                report.setAssignedOfficerBadge(null);
                report.setAssignedOfficerStation(null);
            }
            if (userId.equals(report.getVerifiedByOfficerId())) report.setVerifiedByOfficerId(null);
        });
        crimeReportRepository.saveAll(remainingReports);
        crimeReportRepository.deleteAllInBatch(reportsToDelete);

        List<ConsumerComplaint> complaintsToDelete = complaintRepository.findAll().stream()
                .filter(complaint -> userId.equals(complaint.getComplainantId())).toList();
        List<ConsumerComplaint> remainingComplaints = complaintRepository.findAll().stream()
                .filter(complaint -> !userId.equals(complaint.getComplainantId())).toList();
        remainingComplaints.forEach(complaint -> {
            if (userId.equals(complaint.getAssignedOfficerId())) {
                complaint.setAssignedOfficerId(null);
                complaint.setAssignedOfficerName(null);
            }
        });
        complaintRepository.saveAll(remainingComplaints);
        complaintRepository.deleteAllInBatch(complaintsToDelete);
        sosRepository.deleteAllInBatch(sosRepository.findAll().stream()
                .filter(sos -> userId.equals(sos.getCitizenId())).toList());
        notificationRepository.deleteAllInBatch(notificationRepository.findAll().stream()
                .filter(notification -> userId.equals(notification.getUserId())).toList());
        userRepository.delete(target);

        auditService.log(admin.getId(), admin.getFullName(), admin.getRole(),
                "DELETE_USER_ACCOUNT", deletedName,
                "Admin deleted account [" + deletedName + "] with ID [" + userId + "].",
                "SUCCESS", userId, ipAddress);
        return Map.of("success", true, "deletedUserId", userId);
    }

    @Transactional
    public Map<String, Object> updateAssignedDistrict(
            String userId, String district, User admin, String ipAddress) {
        String assignedDistrict = district == null ? "" : district.trim();
        if (assignedDistrict.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Select a district for this DNCRP officer.");
        }
        User authority = userRepository.findById(userId).orElse(null);
        if (authority == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "User not found.");
        }
        if (!"CONSUMER_RIGHTS".equals(authority.getRole())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "District assignment applies only to DNCRP officers.");
        }
        authority.setAssignedDistrict(assignedDistrict);
        userRepository.save(authority);
        auditService.log(admin.getId(), admin.getFullName(), admin.getRole(),
                "UPDATE_DNCRP_OFFICER_DISTRICT", authority.getFullName(),
                "DNCRP officer district assigned to [" + assignedDistrict + "].",
                "SUCCESS", authority.getId(), ipAddress);
        return Map.of("success", true, "user", authority);
    }

    @Transactional
    public Map<String, Object> createUser(Map<String, Object> data, User admin, String ipAddress) {
        String fullName = text(data.get("fullName"));
        String email = text(data.get("email"));
        String phone = text(data.get("phone"));
        String nidNumber = text(data.get("nidNumber"));
        String role = text(data.get("role"));
        String password = text(data.get("password"));
        String badgeNumber = text(data.get("badgeNumber"));
        String designation = text(data.get("designation"));
        String department = text(data.get("department"));
        String assignedDistrict = text(data.get("assignedDistrict"));
        String station = text(data.containsKey("stationOrThana")
                ? data.get("stationOrThana") : "Central Command, Dhaka");
        if (blank(fullName) || blank(email) || blank(phone) || blank(nidNumber) || blank(role)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Missing mandatory user fields (Full Name, NID, Email, Phone, Role).");
        }
        if ("CONSUMER_RIGHTS".equals(role) && blank(designation)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DNCRP officer category is required.");
        }
        if ("CONSUMER_RIGHTS".equals(role)) {
            assignedDistrict = assignedDistrict == null ? "" : assignedDistrict.trim();
            if (assignedDistrict.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Select a district for this DNCRP officer.");
            }
            department = "DNCRP Headquarter, " + assignedDistrict;
            station = "DNCRP " + assignedDistrict + " District Office";
        }

        String temporaryPassword = password == null ? "" : password.trim();
        if (temporaryPassword.isEmpty()) {
            StringBuilder generated = new StringBuilder("SentX#");
            for (int i = 0; i < 6; i++) {
                generated.append(TEMP_PASSWORD_CHARACTERS[
                        SECURE_RANDOM.nextInt(TEMP_PASSWORD_CHARACTERS.length)]);
            }
            temporaryPassword = generated.append('!').toString();
        }

        String normalizedNid = ModelNormalizers.normalizeNid(nidNumber);
        String normalizedEmail = ModelNormalizers.normalizeEmail(email);
        String normalizedPhone = ModelNormalizers.normalizePhone(phone);
        List<User> users = userRepository.findAll();
        if (users.stream().anyMatch(user ->
                ModelNormalizers.normalizeNid(user.getNidNumber()).equals(normalizedNid))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "NID number is already assigned to an existing account.");
        }
        if (users.stream().anyMatch(user -> normalizedEmail.equals(user.getEmail()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Email address already exists.");
        }
        if (users.stream().anyMatch(user ->
                ModelNormalizers.normalizePhone(user.getPhone()).equals(normalizedPhone))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Phone number already exists.");
        }

        String userId = "user-" + role.substring(0, Math.min(3, role.length())).toLowerCase()
                + "-" + System.currentTimeMillis();
        boolean authorityRole = Set.of("POLICE", "CONSUMER_RIGHTS", "ADMIN").contains(role);
        User user = new User();
        user.setId(userId);
        user.setNidNumber(normalizedNid);
        user.setFullName(fullName.trim());
        user.setEmail(normalizedEmail);
        user.setPhone(normalizedPhone);
        user.setRole(role);
        user.setBadgeNumber(trimOrNull(badgeNumber));
        user.setDesignation(trimOrNull(designation));
        user.setDepartment(trimOrNull(department));
        user.setAssignedDistrict(trimOrNull(assignedDistrict));
        user.setStationOrThana(station == null ? null : station.trim());
        user.setNidVerified(true);
        user.setEmailVerified(true);
        user.setMustChangePassword(authorityRole);
        user.setCreatedAt(ModelNormalizers.utcNowIso());
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        userRepository.save(user);

        Map<String, Object> emailResult = emailService.sendTemporaryPassword(
                normalizedEmail, fullName.trim(), role, trimOrNull(designation),
                trimOrNull(badgeNumber), station == null ? null : station.trim(), temporaryPassword);
        auditService.log(admin.getId(), admin.getFullName(), admin.getRole(),
                "CREATE_AUTHORITY_USER", "USER_REGISTRY",
                "Admin provisioned new account [" + fullName.trim() + "] with role [" + role
                        + "] and temporary credentials. Station: [" + (station == null ? "" : station.trim()) + "].",
                "SUCCESS", userId, ipAddress);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("user", user);
        result.put("emailDispatched", Boolean.TRUE.equals(emailResult.get("success")));
        result.put("emailMode", emailResult.get("mode"));
        result.put("emailMessage", emailResult.get("message"));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> reports() {
        List<CrimeReport> reports = new ArrayList<>(crimeReportRepository.findAll());
        reports.sort(Comparator.comparing(CrimeReport::getSubmittedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return Map.of("success", true, "total", reports.size(), "reports", reports);
    }

    @Transactional
    public Map<String, Object> logAuditExport(Object recordCount, User admin, String ipAddress) {
        Object count = recordCount == null ? 0 : recordCount;
        auditService.log(admin.getId(), admin.getFullName(), admin.getRole(),
                "EXPORT_AUDIT_TRAIL_CSV", "AUDIT_SYSTEM",
                "Admin exported " + count + " system audit log records to CSV.",
                "SUCCESS", null, ipAddress);
        return Map.of("success", true);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> auditLogs(String role, String action, int limit) {
        List<?> logs;
        if (limit >= 0) {
            logs = auditService.getLogs(role, action, limit);
        } else {
            List<?> all = auditService.getLogs(role, action, Integer.MAX_VALUE);
            logs = all.subList(0, Math.max(0, all.size() + limit));
        }
        return Map.of("success", true, "totalLogs", logs.size(), "logs", logs);
    }

    public Map<String, Object> securityConfig() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("porichoyMockMode", porichoyApiKey == null || porichoyApiKey.isBlank());
        config.put("jwtExpirationHours", jwtExpirationHours);
        config.put("aiModel", "SentinelX-CrimeRisk-GradientBoostedTree v2.4 (Demo)");
        config.put("heatmapAccessRole", "POLICE, ADMIN");
        config.put("aiPredictionAccessRole", "ADMIN ONLY");
        config.put("nidVerificationEnforced", true);
        return Map.of("success", true, "config", config);
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
