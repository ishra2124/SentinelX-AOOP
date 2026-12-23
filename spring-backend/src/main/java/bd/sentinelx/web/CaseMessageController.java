package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.CaseMessage;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.persistence.repository.CaseMessageRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.JurisdictionService;
import bd.sentinelx.service.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cases")
public class CaseMessageController {

    private static final Logger LOGGER = Logger.getLogger(CaseMessageController.class.getName());

    private final AuthContext authContext;
    private final CaseMessageRepository caseMessageRepository;
    private final CrimeReportRepository crimeReportRepository;
    private final ConsumerComplaintRepository consumerComplaintRepository;
    private final JurisdictionService jurisdictionService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final HttpServletRequest request;

    public CaseMessageController(
            AuthContext authContext,
            CaseMessageRepository caseMessageRepository,
            CrimeReportRepository crimeReportRepository,
            ConsumerComplaintRepository consumerComplaintRepository,
            JurisdictionService jurisdictionService,
            NotificationService notificationService,
            AuditService auditService,
            HttpServletRequest request) {
        this.authContext = authContext;
        this.caseMessageRepository = caseMessageRepository;
        this.crimeReportRepository = crimeReportRepository;
        this.consumerComplaintRepository = consumerComplaintRepository;
        this.jurisdictionService = jurisdictionService;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.request = request;
    }

    @GetMapping("/{caseId}/messages")
    @Transactional
    public ResponseEntity<Map<String, Object>> getMessages(@PathVariable("caseId") String caseId) {
        User user = authContext.currentUser();
        CaseContext context = resolveCaseContext(caseId);
        if (!canAccessCase(user, context.caseType(), context.report(), context.complaint())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "error", "Access Denied: You are not authorized to view messages for this case."));
        }

        List<CaseMessage> messages = caseMessageRepository.findAll().stream()
                .filter(message -> context.aliasIds().contains(message.getCaseId()))
                .sorted(Comparator.comparing(
                        CaseMessage::getTimestamp,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();

        List<CaseMessage> repairedMessages = new ArrayList<>();
        for (CaseMessage message : messages) {
            if (!context.canonicalId().equals(message.getCaseId())) {
                message.setCaseId(context.canonicalId());
                repairedMessages.add(message);
            }
        }
        if (!repairedMessages.isEmpty()) {
            caseMessageRepository.saveAll(repairedMessages);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("caseId", context.canonicalId());
        response.put("count", messages.size());
        response.put("messages", messages);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{caseId}/messages")
    @Transactional
    public ResponseEntity<Map<String, Object>> postMessage(
            @PathVariable("caseId") String caseId,
            @RequestBody(required = false) Map<String, Object> requestBody) {
        User user = authContext.currentUser();
        Map<String, Object> data = requestBody == null ? Map.of() : requestBody;
        String messageText = trimmedMessage(data.get("message"));
        String attachmentUrl = optionalString(data.get("attachmentUrl"));
        String attachmentName = optionalString(data.get("attachmentName"));
        String attachmentType = optionalString(data.get("attachmentType"));
        String requestedCaseType = stringValue(data.get("caseType")).strip().toUpperCase(Locale.ROOT);
        boolean officialNotice = isTruthy(data.get("isOfficialNotice"));

        if (messageText.isEmpty() && !isTruthy(data.get("attachmentUrl"))) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Message body or attachment is required."));
        }

        CaseContext context = resolveCaseContext(caseId);
        String effectiveCaseType = requestedCaseType.isEmpty() ? context.caseType() : requestedCaseType;
        if (!canAccessCase(user, effectiveCaseType, context.report(), context.complaint())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "error", "Access Denied: You are not authorized to post messages to this case."));
        }

        String badge = isTruthy(user.getBadgeNumber())
                ? user.getBadgeNumber()
                : (isTruthy(user.getDesignation()) ? user.getDesignation() : null);
        CaseMessage newMessage = new CaseMessage();
        newMessage.setId("msg-" + System.currentTimeMillis() + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 6));
        newMessage.setCaseId(context.canonicalId());
        newMessage.setCaseType(effectiveCaseType);
        newMessage.setSenderId(user.getId());
        newMessage.setSenderName(user.getFullName());
        newMessage.setSenderRole(user.getRole());
        newMessage.setSenderBadge(badge);
        newMessage.setMessage(messageText);
        newMessage.setAttachmentUrl(attachmentUrl);
        newMessage.setAttachmentName(attachmentName);
        newMessage.setAttachmentType(attachmentType);
        newMessage.setIsOfficialNotice(officialNotice);
        newMessage.setTimestamp(ModelNormalizers.utcNowIso());
        CaseMessage savedMessage = caseMessageRepository.save(newMessage);

        notifyCounterpart(user, context, effectiveCaseType, messageText, attachmentName, officialNotice);
        auditService.log(
                user.getId(),
                user.getFullName(),
                user.getRole(),
                "CASE_MESSAGE_SENT",
                "CASE_MESSAGE",
                "Sent case message on " + effectiveCaseType + " [" + context.canonicalId()
                        + "]. Official Notice: " + (officialNotice ? "True" : "False"),
                "SUCCESS",
                context.canonicalId(),
                request.getRemoteAddr());

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "message", savedMessage));
    }

    private CaseContext resolveCaseContext(String rawCaseId) {
        String cleanId = rawCaseId == null ? "" : rawCaseId.strip();
        CrimeReport report = crimeReportRepository.findAll().stream()
                .filter(candidate -> cleanId.equals(candidate.getCaseId()) || cleanId.equals(candidate.getId()))
                .findFirst()
                .orElse(null);
        if (report != null) {
            return new CaseContext(
                    report.getCaseId(),
                    aliases(cleanId, report.getCaseId(), report.getId()),
                    "CRIME",
                    report,
                    null);
        }

        ConsumerComplaint complaint = consumerComplaintRepository.findAll().stream()
                .filter(candidate -> cleanId.equals(candidate.getTrackingNumber())
                        || cleanId.equals(candidate.getId()))
                .findFirst()
                .orElse(null);
        if (complaint != null) {
            return new CaseContext(
                    complaint.getTrackingNumber(),
                    aliases(cleanId, complaint.getTrackingNumber(), complaint.getId()),
                    "CONSUMER",
                    null,
                    complaint);
        }

        String fallbackType = cleanId.startsWith("DNCRP-") || cleanId.startsWith("comp-")
                ? "CONSUMER"
                : "CRIME";
        return new CaseContext(cleanId, Set.of(cleanId), fallbackType, null, null);
    }

    private boolean canAccessCase(
            User user, String caseType, CrimeReport report, ConsumerComplaint complaint) {
        String role = user.getRole();
        if ("ADMIN".equals(role)) {
            return true;
        }
        if ("CITIZEN".equals(role)) {
            if ("CRIME".equals(caseType) && report != null) {
                return user.getId().equals(report.getReporterId());
            }
            if ("CONSUMER".equals(caseType) && complaint != null) {
                return user.getId().equals(complaint.getComplainantId());
            }
            return false;
        }
        if ("POLICE".equals(role)) {
            if (!"CRIME".equals(caseType) || report == null) {
                return false;
            }
            if (user.getId().equals(report.getAssignedOfficerId())) {
                return true;
            }
            return isTruthy(user.getStationOrThana())
                    && isTruthy(report.getThana())
                    && jurisdictionService.isSameThana(user.getStationOrThana(), report.getThana());
        }
        if ("CONSUMER_RIGHTS".equals(role)) {
            if (!"CONSUMER".equals(caseType) || complaint == null || !isTruthy(complaint.getShopDistrict())) {
                return false;
            }
            String officerDistrict = jurisdictionService.getConsumerOfficerDistrict(user);
            return isTruthy(officerDistrict)
                    && jurisdictionService.isConsumerDistrictMatch(officerDistrict, complaint.getShopDistrict());
        }
        return false;
    }

    private void notifyCounterpart(
            User sender,
            CaseContext context,
            String caseType,
            String messageText,
            String attachmentName,
            boolean officialNotice) {
        try {
            String preview = messageText.isEmpty()
                    ? "[Attachment: " + (isTruthy(attachmentName) ? attachmentName : "File") + "]"
                    : messageText;
            if (preview.length() > 80) {
                preview = preview.substring(0, 77) + "...";
            }

            if ("CRIME".equals(caseType) && context.report() != null) {
                CrimeReport report = context.report();
                if ("POLICE".equals(sender.getRole()) || "ADMIN".equals(sender.getRole())) {
                    notificationService.createCaseNotification(
                            report.getReporterId(),
                            "🚨 Officer Inquiry on Case " + context.canonicalId(),
                            sender.getFullName() + " ("
                                    + fallback(fallback(sender.getBadgeNumber(), sender.getDesignation()),
                                            "Investigating Officer")
                                    + "): \"" + preview + "\"",
                            context.canonicalId());
                } else if ("CITIZEN".equals(sender.getRole())) {
                    String targetOfficerId = fallback(report.getAssignedOfficerId(), report.getVerifiedByOfficerId());
                    if (isTruthy(targetOfficerId)) {
                        notificationService.createCaseNotification(
                                targetOfficerId,
                                "Citizen Reply on Case " + context.canonicalId(),
                                sender.getFullName() + " replied: \"" + preview + "\"",
                                context.canonicalId());
                    }
                }
            } else if ("CONSUMER".equals(caseType) && context.complaint() != null) {
                ConsumerComplaint complaint = context.complaint();
                if ("CONSUMER_RIGHTS".equals(sender.getRole()) || "ADMIN".equals(sender.getRole())) {
                    String titlePrefix = officialNotice
                            ? "⚖️ Official Hearing Notice"
                            : "⚖️ DNCRP Inquiry";
                    notificationService.createComplaintNotification(
                            complaint.getComplainantId(),
                            titlePrefix + " - " + context.canonicalId(),
                            sender.getFullName() + " (DNCRP): \"" + preview + "\"",
                            context.canonicalId());
                } else if ("CITIZEN".equals(sender.getRole())
                        && isTruthy(complaint.getAssignedOfficerId())) {
                    notificationService.createComplaintNotification(
                            complaint.getAssignedOfficerId(),
                            "Complainant Reply on " + context.canonicalId(),
                            sender.getFullName() + " replied: \"" + preview + "\"",
                            context.canonicalId());
                }
            }
        } catch (Exception exception) {
            LOGGER.log(Level.WARNING, "Failed to generate in-app case-message notification.", exception);
        }
    }

    private static Set<String> aliases(String... values) {
        Set<String> aliases = new HashSet<>();
        for (String value : values) {
            if (value != null) {
                aliases.add(value);
            }
        }
        return aliases;
    }

    private static String trimmedMessage(Object value) {
        return value instanceof String string ? string.strip() : "";
    }

    private static String optionalString(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof String string ? string : value.toString();
    }

    private static String stringValue(Object value) {
        return value == null ? "" : (value instanceof String string ? string : value.toString());
    }

    private static boolean isTruthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0.0;
        }
        if (value instanceof String string) {
            return !string.isEmpty();
        }
        if (value instanceof Collection<?> collection) {
            return !collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return !map.isEmpty();
        }
        return true;
    }

    private static String fallback(String preferred, String alternate) {
        return isTruthy(preferred) ? preferred : alternate;
    }

    private record CaseContext(
            String canonicalId,
            Set<String> aliasIds,
            String caseType,
            CrimeReport report,
            ConsumerComplaint complaint) {
    }
}
