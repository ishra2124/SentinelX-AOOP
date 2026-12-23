package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.ShopReputation;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.ShopReputationRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.EmailService;
import bd.sentinelx.service.JurisdictionService;
import bd.sentinelx.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Spring implementation of the consumer route operations not already provided by
 * {@link ConsumerRegistryController} (the existing barcode GET/POST pair).
 */
@RestController
@RequestMapping("/api/consumer")
public class ConsumerRoutesController {

    private static final String[] ALLOWED_ROLES = {"CONSUMER_RIGHTS", "ADMIN"};
    private static final String INTAKE = "Complaint Intake Officer";
    private static final String INVESTIGATION = "Investigation Officer";
    private static final String ADJUDICATION = "Adjudication Officer";
    private static final Set<String> ACTIVE_CASE_STATUSES = Set.of(
            "VERIFIED", "INVESTIGATION", "INVESTIGATION_SUMMARY",
            "ADJUDICATION_REVIEW", "FINAL_DECISION");

    private final AuthContext authContext;
    private final ConsumerComplaintRepository complaintRepository;
    private final ShopReputationRepository shopRepository;
    private final UserRepository userRepository;
    private final JurisdictionService jurisdictionService;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final ObjectMapper objectMapper;
    private final HttpServletRequest request;

    public ConsumerRoutesController(
            AuthContext authContext,
            ConsumerComplaintRepository complaintRepository,
            ShopReputationRepository shopRepository,
            UserRepository userRepository,
            JurisdictionService jurisdictionService,
            AuditService auditService,
            NotificationService notificationService,
            EmailService emailService,
            ObjectMapper objectMapper,
            HttpServletRequest request) {
        this.authContext = authContext;
        this.complaintRepository = complaintRepository;
        this.shopRepository = shopRepository;
        this.userRepository = userRepository;
        this.jurisdictionService = jurisdictionService;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.emailService = emailService;
        this.objectMapper = objectMapper;
        this.request = request;
    }

    @GetMapping("/dashboard-summary")
    public Map<String, Object> dashboardSummary(
            @RequestParam(defaultValue = "jurisdiction") String scope) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        List<ConsumerComplaint> complaints = complaintRepository.findAll();
        List<ShopReputation> shops = shopRepository.findAll();
        Map<String, Object> stats = new LinkedHashMap<>();

        if ("CONSUMER_RIGHTS".equals(user.getRole())) {
            String station = valueOrEmpty(user.getStationOrThana());
            boolean intakeOfficer = normalized(user.getDesignation()).equals(normalized(INTAKE));
            JurisdictionService.ConsumerJurisdiction keywords =
                    jurisdictionService.parseConsumerJurisdiction(station);
            String thanaKeyword = keywords == null ? "" : valueOrEmpty(keywords.thanaKeyword());
            String districtKeyword = keywords == null ? "" : valueOrEmpty(keywords.districtKeyword());

            long newComplaints = complaints.stream()
                    .filter(c -> in(c.getStatus(), "SUBMITTED", "UNDER_REVIEW"))
                    .filter(c -> intakeOfficer
                            ? officerMatchesComplaint(user, c)
                                    && "INTAKE".equals(valueOrDefault(c.getWorkflowQueue(), "INTAKE"))
                            : Objects.equals(c.getAssignedOfficerId(), user.getId())
                                    || officerMatchesComplaint(user, c))
                    .count();
            long underReview = complaints.stream()
                    .filter(c -> "UNDER_REVIEW".equals(c.getStatus()))
                    .filter(c -> intakeOfficer
                            ? officerMatchesComplaint(user, c)
                                    && "INTAKE".equals(valueOrDefault(c.getWorkflowQueue(), "INTAKE"))
                            : Objects.equals(c.getAssignedOfficerId(), user.getId())
                                    || officerMatchesComplaint(user, c))
                    .count();
            long activeInvestigations = complaints.stream()
                    .filter(c -> ACTIVE_CASE_STATUSES.contains(c.getStatus()))
                    .filter(c -> isAssignedByIdOrName(user, c) || officerMatchesComplaint(user, c))
                    .count();
            long resolvedCases = complaints.stream()
                    .filter(c -> "RESOLVED".equals(c.getStatus()))
                    .filter(c -> isAssignedByIdOrName(user, c) || officerMatchesComplaint(user, c))
                    .count();

            List<ShopReputation> jurisdictionShops = shops.stream()
                    .filter(s -> jurisdictionService.isConsumerInJurisdiction(
                            station, s.getThana(), s.getDistrict()))
                    .toList();
            if (jurisdictionShops.isEmpty()) {
                jurisdictionShops = shops;
            }
            long penalizedShops = jurisdictionShops.stream()
                    .filter(s -> numberOrZero(s.getVerifiedFinesCount()) > 0)
                    .count();
            long myAssignedCount = complaints.stream()
                    .filter(c -> isAssignedByIdOrName(user, c))
                    .count();
            long unassignedInJurisdiction = complaints.stream()
                    .filter(c -> {
                        boolean queueItem = intakeOfficer
                                ? officerMatchesComplaint(user, c)
                                        && "INTAKE".equals(valueOrDefault(c.getWorkflowQueue(), "INTAKE"))
                                        && in(c.getStatus(), "SUBMITTED", "UNDER_REVIEW")
                                : isFalsy(c.getAssignedOfficerId())
                                        && isFalsy(c.getAssignedOfficerName())
                                        && isFalsy(c.getPendingOfficerId())
                                        && officerMatchesComplaint(user, c);
                        return queueItem && !in(c.getStatus(), "RESOLVED", "REJECTED");
                    })
                    .count();

            stats.put("newComplaints", newComplaints);
            stats.put("underReview", underReview);
            stats.put("activeInvestigations", activeInvestigations);
            stats.put("resolvedCases", resolvedCases);
            stats.put("totalRegisteredShops", jurisdictionShops.size());
            stats.put("penalizedShopsCount", penalizedShops);
            stats.put("myAssignedCount", myAssignedCount);
            stats.put("unassignedJurisdictionCount", unassignedInJurisdiction);
            stats.put("jurisdiction", isFalsy(station) ? "National Directorate HQ" : station);
            stats.put("thanaKeyword", thanaKeyword);
            stats.put("districtKeyword", firstTruthy(districtKeyword,
                    user.getAssignedDistrict(), "Dhaka"));
        } else {
            stats.put("newComplaints", complaints.stream()
                    .filter(c -> "SUBMITTED".equals(c.getStatus())).count());
            stats.put("underReview", complaints.stream()
                    .filter(c -> "UNDER_REVIEW".equals(c.getStatus())).count());
            stats.put("activeInvestigations", complaints.stream()
                    .filter(c -> ACTIVE_CASE_STATUSES.contains(c.getStatus())).count());
            stats.put("resolvedCases", complaints.stream()
                    .filter(c -> "RESOLVED".equals(c.getStatus())).count());
            stats.put("totalRegisteredShops", shops.size());
            stats.put("penalizedShopsCount", shops.stream()
                    .filter(s -> numberOrZero(s.getVerifiedFinesCount()) > 0).count());
            stats.put("myAssignedCount", complaints.size());
            stats.put("unassignedJurisdictionCount", complaints.stream()
                    .filter(c -> isFalsy(c.getAssignedOfficerId())).count());
            stats.put("jurisdiction", "National Directorate HQ (All Divisions)");
            stats.put("thanaKeyword", "");
            stats.put("districtKeyword", "");
        }
        return linked("success", true, "stats", stats);
    }

    @GetMapping("/complaints")
    public Map<String, Object> getComplaints(
            @RequestParam(defaultValue = "jurisdiction") String scope,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String thana,
            @RequestParam(name = "issueType", required = false) String issueType) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        String station = valueOrEmpty(user.getStationOrThana());
        List<ConsumerComplaint> records = complaintRepository.findAll(
                Sort.by(Sort.Direction.DESC, "submittedAt")).stream()
                .filter(c -> isUnfiltered(status) || Objects.equals(status, c.getStatus()))
                .filter(c -> isUnfiltered(district) || sqlIlikeContains(c.getShopDistrict(), district))
                .filter(c -> isUnfiltered(thana) || sqlIlikeContains(c.getShopThana(), thana))
                .filter(c -> isUnfiltered(issueType) || Objects.equals(issueType, c.getIssueType()))
                .toList();
        List<ConsumerComplaint> filtered;

        if ("CONSUMER_RIGHTS".equals(user.getRole())) {
            String designation = normalized(user.getDesignation());
            if (designation.equals(normalized(INTAKE))) {
                filtered = records.stream()
                        .filter(c -> officerMatchesComplaint(user, c)
                                && (Objects.equals(user.getId(), c.getAssignedOfficerId())
                                        || in(c.getStatus(), "SUBMITTED", "UNDER_REVIEW", "REJECTED",
                                                "INVESTIGATION", "INVESTIGATION_SUMMARY",
                                                "ADJUDICATION_REVIEW", "FINAL_DECISION", "RESOLVED")
                                        || in(valueOrDefault(c.getWorkflowQueue(), "INTAKE"),
                                                "INTAKE", "REJECTED", "INVESTIGATION",
                                                "ADJUDICATION", "COMPLETED")))
                        .toList();
            } else if (designation.equals(normalized(INVESTIGATION))) {
                filtered = records.stream()
                        .filter(c -> Objects.equals(user.getId(), c.getAssignedOfficerId())
                                || Objects.equals(user.getId(), c.getPendingOfficerId())
                                || officerMatchesComplaint(user, c)
                                        && "INVESTIGATION".equals(c.getWorkflowQueue())
                                        && in(c.getStatus(), "UNDER_REVIEW", "INVESTIGATION")
                                || "INVESTIGATION_SUMMARY".equals(c.getStatus())
                                || in(c.getWorkflowQueue(), "ADJUDICATION", "COMPLETED"))
                        .toList();
            } else if (designation.equals(normalized(ADJUDICATION))) {
                filtered = records.stream()
                        .filter(c -> Objects.equals(user.getId(), c.getAssignedOfficerId())
                                || Objects.equals(user.getId(), c.getPendingOfficerId())
                                || "INVESTIGATION_SUMMARY".equals(c.getStatus()))
                        .toList();
            } else {
                filtered = records.stream()
                        .filter(c -> jurisdictionService.isConsumerInJurisdiction(
                                        station, c.getShopThana(), c.getShopDistrict())
                                || officerMatchesComplaint(user, c)
                                || Objects.equals(user.getId(), c.getAssignedOfficerId())
                                || sameName(user.getFullName(), c.getAssignedOfficerName()))
                        .toList();
            }
        } else if ("my_cases".equals(scope)) {
            filtered = records.stream()
                    .filter(c -> Objects.equals(user.getId(), c.getAssignedOfficerId())
                            || sameName(user.getFullName(), c.getAssignedOfficerName()))
                    .toList();
        } else if ("unassigned".equals(scope)) {
            filtered = records.stream()
                    .filter(c -> isFalsy(c.getAssignedOfficerId())
                            && isFalsy(c.getAssignedOfficerName())
                            && isFalsy(c.getPendingOfficerId()))
                    .toList();
        } else if ("jurisdiction".equals(scope) && !isFalsy(station)) {
            filtered = records.stream()
                    .filter(c -> jurisdictionService.isConsumerInJurisdiction(
                            station, c.getShopThana(), c.getShopDistrict()))
                    .toList();
        } else {
            filtered = records;
        }

        return linked("success", true, "complaints", filtered,
                "officerStation", station, "scope", scope);
    }

    @PostMapping("/complaints/{complaintId}/claim")
    public ResponseEntity<Map<String, Object>> claimComplaint(@PathVariable String complaintId) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        ConsumerComplaint complaint = complaintRepository.findById(complaintId).orElse(null);
        if (complaint == null) {
            return error(HttpStatus.NOT_FOUND, "Complaint not found.");
        }
        if (!"CONSUMER_RIGHTS".equals(user.getRole())) {
            return error(HttpStatus.FORBIDDEN, "Only DNCRP officers can accept a dispute.");
        }
        if (!isFalsy(complaint.getPendingOfficerId())
                && !Objects.equals(complaint.getPendingOfficerId(), user.getId())) {
            return error(HttpStatus.FORBIDDEN,
                    "This case is awaiting acceptance by another officer.");
        }

        String category = normalized(user.getDesignation());
        if (category.equals(normalized(INTAKE))) {
            return error(HttpStatus.FORBIDDEN,
                    "Complaint Intake Officers review, hand over, or reject disputes; they do not take charge of cases.");
        } else if (category.equals(normalized(INVESTIGATION))) {
            if (!isFalsy(complaint.getAssignedOfficerId())
                    && !Objects.equals(complaint.getAssignedOfficerId(), user.getId())) {
                return error(HttpStatus.FORBIDDEN,
                        "Only the Investigation Officer assigned during handover can accept this case.");
            }
            if (!in(complaint.getStatus(), "UNDER_REVIEW", "INVESTIGATION")
                    || !isFalsy(complaint.getAssignedOfficerId())
                            && !Objects.equals(complaint.getAssignedOfficerId(), user.getId())
                            && !"INVESTIGATION".equals(complaint.getWorkflowQueue())) {
                return error(HttpStatus.CONFLICT,
                        "Only an investigation case handed over to you can be accepted.");
            }
            complaint.setStatus("INVESTIGATION");
            complaint.setWorkflowQueue("INVESTIGATION");
        } else if (category.equals(normalized(ADJUDICATION))) {
            if (!isFalsy(complaint.getAssignedOfficerId())
                    && !Objects.equals(complaint.getAssignedOfficerId(), user.getId())) {
                return error(HttpStatus.FORBIDDEN,
                        "Only the Adjudication Officer assigned during handover can accept this case.");
            }
            if (!in(complaint.getStatus(), "INVESTIGATION_SUMMARY", "ADJUDICATION_REVIEW")
                    || !isFalsy(complaint.getAssignedOfficerId())
                            && !Objects.equals(complaint.getAssignedOfficerId(), user.getId())
                            && !"ADJUDICATION".equals(complaint.getWorkflowQueue())) {
                return error(HttpStatus.CONFLICT,
                        "Only an investigation report handed over to you can be accepted.");
            }
            complaint.setStatus("ADJUDICATION_REVIEW");
            complaint.setWorkflowQueue("ADJUDICATION");
        } else if (in(complaint.getStatus(), "INVESTIGATION_SUMMARY", "ADJUDICATION_REVIEW")) {
            complaint.setStatus("ADJUDICATION_REVIEW");
            complaint.setWorkflowQueue("ADJUDICATION");
        } else {
            complaint.setStatus("INVESTIGATION");
            complaint.setWorkflowQueue("INVESTIGATION");
        }

        complaint.setAssignedOfficerId(user.getId());
        complaint.setAssignedOfficerName(user.getFullName());
        complaint.setPendingOfficerId(null);
        complaint.setPendingOfficerName(null);
        addTimeline(complaint, user, complaint.getStatus(),
                "Accepted into " + user.getDesignation() + " queue by " + user.getFullName()
                        + " (" + firstTruthy(user.getBadgeNumber(), "DNCRP officer") + ").");
        complaint = complaintRepository.save(complaint);

        auditService.log(user.getId(), user.getFullName(), user.getRole(),
                "CLAIM_CONSUMER_DISPUTE", complaint.getTrackingNumber(),
                "Authority " + user.getFullName() + " claimed consumer dispute ["
                        + complaint.getTrackingNumber() + "].",
                "SUCCESS", complaint.getId(), request.getRemoteAddr());
        notificationService.createComplaintNotification(complaint.getComplainantId(),
                "Authority Assigned: " + complaint.getTrackingNumber(),
                user.getFullName() + " has accepted your dispute into the "
                        + user.getDesignation() + " queue.",
                complaint.getId());
        return ResponseEntity.ok(linked("success", true, "complaint", complaint,
                "message", "Successfully claimed dispute " + complaint.getTrackingNumber() + "."));
    }

    @PostMapping("/complaints/{complaintId}/status")
    public ResponseEntity<Map<String, Object>> updateComplaintStatus(
            @PathVariable String complaintId,
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> data = body == null ? Map.of() : body;
        String status = stringValue(data.get("status"));
        String inspectorNotes = stringValue(data.get("inspectorNotes"));
        String penaltyImposed = stringValue(data.get("penaltyImposed"));
        Object rawFineAmount = data.get("fineAmount");
        Object rawRewardAmount = data.get("rewardAmount");
        String note = stringValue(data.get("note"));
        String handoffOfficerId = stringValue(data.get("handoffOfficerId"));
        Double parsedRewardAmount = null;
        Double parsedFineAmount = null;

        if (rawFineAmount != null && "RESOLVED".equals(status)) {
            try {
                parsedFineAmount = nonNegativeNumber(rawFineAmount);
            } catch (IllegalArgumentException exception) {
                return error(HttpStatus.BAD_REQUEST,
                        "Fine amount must be a valid non-negative number.");
            }
        }
        if (rawRewardAmount != null && "RESOLVED".equals(status)) {
            try {
                parsedRewardAmount = nonNegativeNumber(rawRewardAmount);
            } catch (IllegalArgumentException exception) {
                return error(HttpStatus.BAD_REQUEST,
                        "Reward/compensation amount must be a valid non-negative number.");
            }
        }

        ConsumerComplaint complaint = complaintRepository.findById(complaintId).orElse(null);
        if (complaint == null) {
            return error(HttpStatus.NOT_FOUND, "Complaint not found.");
        }

        String officerCategory = valueOrEmpty(user.getDesignation()).strip();
        String workflowCategory = null;
        boolean supervisor = false;
        boolean inJurisdiction = true;
        boolean assigned = false;
        if ("CONSUMER_RIGHTS".equals(user.getRole())) {
            String normalizedCategory = normalized(officerCategory);
            supervisor = !in(normalizedCategory,
                    normalized(INTAKE), normalized(INVESTIGATION), normalized(ADJUDICATION));
            if (normalizedCategory.equals(normalized(INVESTIGATION))
                    || supervisor && ("INVESTIGATION".equals(complaint.getStatus())
                            || "UNDER_REVIEW".equals(complaint.getStatus())
                                    && "INVESTIGATION".equals(status))) {
                workflowCategory = INVESTIGATION;
            } else if (normalizedCategory.equals(normalized(ADJUDICATION))
                    || supervisor && in(complaint.getStatus(),
                            "INVESTIGATION_SUMMARY", "ADJUDICATION_REVIEW", "FINAL_DECISION")) {
                workflowCategory = ADJUDICATION;
            } else {
                workflowCategory = INTAKE;
            }

            if (!ADJUDICATION.equals(workflowCategory)
                    && (penaltyImposed != null || rawRewardAmount != null
                            || in(status, "FINAL_DECISION", "RESOLVED"))) {
                return error(HttpStatus.FORBIDDEN,
                        "Only an Adjudication Officer can record final findings, fines, or citizen compensation.");
            }
            inJurisdiction = officerMatchesComplaint(user, complaint);
            assigned = Objects.equals(complaint.getAssignedOfficerId(), user.getId())
                    || Objects.equals(complaint.getPendingOfficerId(), user.getId())
                    || sameName(user.getFullName(), complaint.getAssignedOfficerName());
            boolean canIntakeReview = INTAKE.equals(workflowCategory)
                    && in(complaint.getStatus(), "SUBMITTED", "UNDER_REVIEW")
                    && inJurisdiction;

            if (!isFalsy(complaint.getPendingOfficerId())
                    && !Objects.equals(complaint.getPendingOfficerId(), user.getId())
                    && in(normalizedCategory, normalized(INVESTIGATION), normalized(ADJUDICATION))) {
                return error(HttpStatus.FORBIDDEN,
                        "Only the officer selected during handover can accept or update this case.");
            }
            if (normalizedCategory.equals(normalized(INVESTIGATION))
                    && !isFalsy(complaint.getAssignedOfficerId())
                    && !Objects.equals(complaint.getAssignedOfficerId(), user.getId())
                    && (in(complaint.getStatus(), "UNDER_REVIEW", "INVESTIGATION")
                            || "INVESTIGATION".equals(complaint.getWorkflowQueue()))) {
                return error(HttpStatus.FORBIDDEN,
                        "Only the assigned Investigation Officer can update or hand over this investigation.");
            }
            if (!inJurisdiction && !assigned && !canIntakeReview) {
                return error(HttpStatus.FORBIDDEN,
                        "Access Denied: Dispute in " + complaint.getShopThana() + ", "
                                + complaint.getShopDistrict()
                                + " is outside your operational jurisdiction.");
            }

            if (!isFalsy(handoffOfficerId)) {
                return handoffComplaint(user, complaint, workflowCategory, supervisor, assigned,
                        status, inspectorNotes, handoffOfficerId);
            }

            if (status != null && isTransitionCategory(workflowCategory)) {
                if (!supervisor && in(workflowCategory, INVESTIGATION, ADJUDICATION) && !assigned) {
                    return error(HttpStatus.FORBIDDEN,
                            "Accept the case before submitting a report or advancing this dispute.");
                }
                if (!isAllowedTransition(workflowCategory, complaint.getStatus(), status)) {
                    return error(HttpStatus.CONFLICT,
                            officerCategory + " cannot move this dispute from "
                                    + complaint.getStatus() + " to " + status + ".");
                }
                if (ADJUDICATION.equals(workflowCategory)
                        && "FINAL_DECISION".equals(status) && isFalsy(inspectorNotes)) {
                    return error(HttpStatus.BAD_REQUEST,
                            "Record the final finding before submitting the decision.");
                }
                if (ADJUDICATION.equals(workflowCategory)
                        && "RESOLVED".equals(status) && isFalsy(inspectorNotes)) {
                    return error(HttpStatus.BAD_REQUEST,
                            "Record the reward or compensation determination before resolving.");
                }
                if (ADJUDICATION.equals(workflowCategory)
                        && "RESOLVED".equals(status) && isFalsy(penaltyImposed)) {
                    return error(HttpStatus.BAD_REQUEST,
                            "Enter the final reward/compensation decision before resolving.");
                }
            }
            if (status != null && INTAKE.equals(workflowCategory) && "REJECTED".equals(status)
                    && !in(complaint.getStatus(), "SUBMITTED", "UNDER_REVIEW")) {
                return error(HttpStatus.FORBIDDEN,
                        "Only an Intake Officer reviewing this complaint can reject it.");
            }
        }

        applyStatusUpdate(complaint, user, status, inspectorNotes, penaltyImposed, note,
                parsedFineAmount, parsedRewardAmount);
        ShopReputation shop = findComplaintShop(complaint);
        if (shop != null && "RESOLVED".equals(status) && !isFalsy(penaltyImposed)) {
            shop.setVerifiedFinesCount(numberOrZero(shop.getVerifiedFinesCount()) + 1);
            shop.setResolvedComplaints(numberOrZero(shop.getResolvedComplaints()) + 1);
            shop.setLastInspectedAt(ModelNormalizers.utcNowIso());
            double trustScore = shop.getTrustScore() == null ? 4.5 : shop.getTrustScore();
            double adjusted = round(trustScore - 0.4, 1);
            shop.setTrustScore(Math.max(1.0, adjusted));
            if (shop.getTrustScore() < 2.0) {
                shop.setComplianceStatus("SUSPENDED");
            } else if (shop.getTrustScore() < 3.5) {
                shop.setComplianceStatus("UNDER_WATCH");
            }
            shopRepository.save(shop);
        }
        complaint = complaintRepository.save(complaint);
        User complainant = isFalsy(complaint.getComplainantId())
                ? null : userRepository.findById(complaint.getComplainantId()).orElse(null);
        String citizenEmail = complainant == null ? null : complainant.getEmail();
        String citizenName = complainant == null
                ? complaint.getComplainantName() : complainant.getFullName();

        sendStatusNotification(complaint, inspectorNotes, penaltyImposed, note);
        if (!isFalsy(citizenEmail) && citizenEmail.contains("@")) {
            try {
                emailService.sendCaseStatusUpdate(citizenEmail, citizenName,
                        complaint.getTrackingNumber(),
                        complaint.getShopName() + " - " + complaint.getProductName(),
                        complaint.getStatus(), user.getFullName(), user.getStationOrThana(),
                        firstTruthy(penaltyImposed, inspectorNotes, note,
                                "Dispute status updated to " + complaint.getStatus() + "."));
            } catch (Exception ignored) {
                // The Python route deliberately ignores email delivery failures after saving.
            }
        }

        auditService.log(user.getId(), user.getFullName(), user.getRole(),
                "REJECTED".equals(complaint.getStatus())
                        ? "REJECT_CONSUMER_COMPLAINT" : "UPDATE_CONSUMER_COMPLAINT",
                complaint.getTrackingNumber(),
                "DNCRP officer updated dispute [" + complaint.getTrackingNumber()
                        + "] to [" + complaint.getStatus() + "]. Penalty: ["
                        + firstTruthy(penaltyImposed, "None") + "].",
                "REJECTED".equals(complaint.getStatus()) ? "FAILED" : "SUCCESS",
                complaint.getId(), request.getRemoteAddr());
        return ResponseEntity.ok(linked("success", true, "complaint", complaint,
                "message", "Consumer complaint record updated."));
    }

    @PostMapping("/complaints/{complaintId}/reward-status")
    public ResponseEntity<Map<String, Object>> updateRewardStatus(
            @PathVariable String complaintId,
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> data = body == null ? Map.of() : body;
        String requestedStatus = stringValue(data.get("rewardStatus"));
        if (!in(requestedStatus, "FINE_COLLECTED", "REWARD_CALCULATED", "APPROVED",
                "READY_FOR_COLLECTION", "PAID")) {
            return error(HttpStatus.BAD_REQUEST, "Invalid reward status.");
        }
        if (!in(user.getRole(), "CONSUMER_RIGHTS", "ADMIN")) {
            return error(HttpStatus.FORBIDDEN,
                    "Only DNCRP officers can update reward status.");
        }
        ConsumerComplaint complaint = complaintRepository.findById(complaintId).orElse(null);
        if (complaint == null) {
            return error(HttpStatus.NOT_FOUND, "Complaint not found.");
        }
        String currentStatus = valueOrDefault(complaint.getRewardStatus(), "FINE_COLLECTED");
        if (!Objects.equals(nextRewardStatus(currentStatus), requestedStatus)) {
            return error(HttpStatus.CONFLICT,
                    "Reward cannot move from " + currentStatus + " to " + requestedStatus + ".");
        }
        complaint.setRewardStatus(requestedStatus);
        if ("READY_FOR_COLLECTION".equals(requestedStatus) && isFalsy(complaint.getPaymentReference())) {
            complaint.setPaymentReference(paymentReference(complaint));
        }
        if ("PAID".equals(requestedStatus)) {
            complaint.setRewardPaidAt(ModelNormalizers.utcNowIso());
        }
        complaint = complaintRepository.save(complaint);
        notificationService.createRewardNotification(complaint.getComplainantId(),
                "Reward Status Updated: " + complaint.getTrackingNumber(),
                "Your 25% citizen reward is " + titleCaseStatus(requestedStatus)
                        + ". Payment reference: "
                        + firstTruthy(complaint.getPaymentReference(), "Pending assignment") + ".",
                complaint.getId());
        return ResponseEntity.ok(linked("success", true, "complaint", complaint));
    }

    @GetMapping("/officers")
    public Map<String, Object> getOfficers() {
        authContext.requireRoles(ALLOWED_ROLES);
        List<Map<String, Object>> officers = userRepository.findAll().stream()
                .filter(user -> "CONSUMER_RIGHTS".equals(user.getRole()))
                .map(user -> linked("id", user.getId(),
                        "fullName", user.getFullName(),
                        "badgeNumber", user.getBadgeNumber(),
                        "designation", user.getDesignation(),
                        "department", user.getDepartment(),
                        "stationOrThana", user.getStationOrThana(),
                        "assignedDistrict", jurisdictionService.getConsumerOfficerDistrict(user)))
                .toList();
        return linked("success", true, "officers", officers);
    }

    @GetMapping("/shops")
    public Map<String, Object> getShops(
            @RequestParam(defaultValue = "all") String scope) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        String station = valueOrEmpty(user.getStationOrThana());
        List<ShopReputation> allShops = shopRepository.findAll(
                Sort.by(Sort.Direction.DESC, "trustScore"));
        List<ShopReputation> shops = "CONSUMER_RIGHTS".equals(user.getRole())
                        && "jurisdiction".equals(scope)
                ? allShops.stream()
                        .filter(shop -> jurisdictionService.isConsumerInJurisdiction(
                                station, shop.getThana(), shop.getDistrict()))
                        .toList()
                : allShops;
        return linked("success", true, "shops", shops);
    }

    @PostMapping("/shops")
    public ResponseEntity<Map<String, Object>> registerShop(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> data = body == null ? Map.of() : body;
        String shopName = stringValue(data.get("shopName"));
        String tradeLicense = stringValue(data.get("tradeLicenseOrBIN"));
        String address = stringValue(data.get("address"));
        String district = stringValue(data.get("district"));
        String thana = stringValue(data.get("thana"));
        String category = data.containsKey("category")
                ? stringValue(data.get("category")) : "General Merchandise";
        String complianceStatus = data.containsKey("complianceStatus")
                ? stringValue(data.get("complianceStatus")) : "GOOD";
        if (isFalsy(shopName) || isFalsy(tradeLicense) || isFalsy(district) || isFalsy(thana)) {
            return error(HttpStatus.BAD_REQUEST,
                    "Shop name, BIN/Trade License, and location are required.");
        }

        ShopReputation shop = new ShopReputation();
        String shopId = "shop-" + System.currentTimeMillis();
        shop.setId(shopId);
        shop.setShopName(shopName.strip());
        shop.setTradeLicenseOrBIN(tradeLicense.strip());
        shop.setAddress(isTruthy(address) ? address.strip() : thana + ", " + district);
        shop.setDistrict(district.strip());
        shop.setThana(thana.strip());
        shop.setCategory(category);
        shop.setTrustScore(4.5);
        shop.setTotalComplaints(0);
        shop.setResolvedComplaints(0);
        shop.setVerifiedFinesCount(0);
        shop.setLastInspectedAt(ModelNormalizers.utcNowIso());
        shop.setComplianceStatus(complianceStatus);
        shop = shopRepository.save(shop);

        auditService.log(user.getId(), user.getFullName(), user.getRole(),
                "REGISTER_MERCHANT_ESTABLISHMENT", tradeLicense,
                "New merchant registered into DNCRP Surveillance index: ["
                        + shopName + "].",
                "SUCCESS", shopId, request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(linked("success", true, "shop", shop));
    }

    private ResponseEntity<Map<String, Object>> handoffComplaint(
            User user,
            ConsumerComplaint complaint,
            String workflowCategory,
            boolean supervisor,
            boolean assigned,
            String status,
            String inspectorNotes,
            String handoffOfficerId) {
        if (INVESTIGATION.equals(workflowCategory) && !supervisor && !assigned) {
            return error(HttpStatus.FORBIDDEN,
                    "Accept the investigation case before submitting a report or handing it over.");
        }
        String targetRole;
        String toStatus;
        if (INTAKE.equals(workflowCategory)) {
            targetRole = INVESTIGATION;
            toStatus = "UNDER_REVIEW";
            if (!in(complaint.getStatus(), "SUBMITTED", "UNDER_REVIEW")) {
                return error(HttpStatus.CONFLICT,
                        "Only a submitted or intake-review complaint can be handed over.");
            }
        } else if (INVESTIGATION.equals(workflowCategory)) {
            targetRole = ADJUDICATION;
            toStatus = "INVESTIGATION_SUMMARY";
            if (!"INVESTIGATION".equals(complaint.getStatus())
                    && !"INVESTIGATION".equals(complaint.getWorkflowQueue())) {
                return error(HttpStatus.CONFLICT,
                        "The dispute is not ready for handover by this officer.");
            }
        } else {
            return error(HttpStatus.FORBIDDEN,
                    "This officer category cannot hand over a dispute.");
        }
        if (status != null && !toStatus.equals(status)) {
            return error(HttpStatus.CONFLICT,
                    "Handover must move the dispute to " + toStatus + ".");
        }

        User handoffOfficer = userRepository.findById(handoffOfficerId)
                .filter(officer -> "CONSUMER_RIGHTS".equals(officer.getRole()))
                .orElse(null);
        if (handoffOfficer == null
                || !normalized(handoffOfficer.getDesignation()).equals(normalized(targetRole))) {
            return error(HttpStatus.BAD_REQUEST,
                    "Select a valid " + targetRole + " for handover.");
        }
        if (!jurisdictionService.isConsumerDistrictMatch(
                jurisdictionService.getConsumerOfficerDistrict(handoffOfficer),
                complaint.getShopDistrict())) {
            return error(HttpStatus.BAD_REQUEST,
                    "Select a " + targetRole + " assigned to " + complaint.getShopDistrict() + ".");
        }
        if (INVESTIGATION.equals(workflowCategory)) {
            if (isFalsy(inspectorNotes) && isFalsy(complaint.getInvestigationSummary())) {
                return error(HttpStatus.BAD_REQUEST,
                        "Submit an investigation summary before handing over the case.");
            }
            if (isTruthy(inspectorNotes)) {
                complaint.setInvestigationSummary(inspectorNotes);
                complaint.setInspectorNotes(inspectorNotes);
            }
            complaint.setAssignedOfficerId(handoffOfficer.getId());
            complaint.setAssignedOfficerName(handoffOfficer.getFullName());
            complaint.setPendingOfficerId(null);
            complaint.setPendingOfficerName(null);
        } else {
            complaint.setAssignedOfficerId(null);
            complaint.setAssignedOfficerName(null);
            complaint.setPendingOfficerId(handoffOfficer.getId());
            complaint.setPendingOfficerName(handoffOfficer.getFullName());
        }
        complaint.setStatus(toStatus);
        complaint.setWorkflowQueue(INTAKE.equals(workflowCategory)
                ? "INVESTIGATION" : "ADJUDICATION");
        addTimeline(complaint, user, complaint.getStatus(),
                "Handover from " + workflowCategory + " " + user.getFullName()
                        + " to " + targetRole + " " + handoffOfficer.getFullName() + ".");
        complaint = complaintRepository.save(complaint);

        notificationService.createComplaintNotification(handoffOfficer.getId(),
                "Case Handover: " + complaint.getTrackingNumber(),
                INVESTIGATION.equals(workflowCategory)
                        ? workflowCategory + " " + user.getFullName() + " assigned a dispute to you."
                        : workflowCategory + " " + user.getFullName()
                                + " sent you a dispute to accept.",
                complaint.getId());
        notificationService.createComplaintNotification(complaint.getComplainantId(),
                "Dispute Progress: " + complaint.getTrackingNumber(),
                "Your dispute has been handed over to the " + targetRole
                        + " for the next stage of review.",
                complaint.getId());
        return ResponseEntity.ok(linked("success", true, "complaint", complaint,
                "message", "Dispute handed over to " + targetRole + " "
                        + handoffOfficer.getFullName() + "."));
    }

    private void applyStatusUpdate(
            ConsumerComplaint complaint,
            User user,
            String status,
            String inspectorNotes,
            String penaltyImposed,
            String note,
            Double parsedFineAmount,
            Double parsedRewardAmount) {
        if (status != null) {
            complaint.setStatus(status);
            if ("REJECTED".equals(status)) {
                complaint.setWorkflowQueue("REJECTED");
            } else if ("INVESTIGATION".equals(status)) {
                complaint.setWorkflowQueue("INVESTIGATION");
            } else if (in(status, "INVESTIGATION_SUMMARY", "ADJUDICATION_REVIEW", "FINAL_DECISION")) {
                complaint.setWorkflowQueue("ADJUDICATION");
            } else if ("RESOLVED".equals(status)) {
                complaint.setWorkflowQueue("COMPLETED");
            }
        }
        if (isTruthy(inspectorNotes)) {
            complaint.setInspectorNotes(inspectorNotes);
            if ("INVESTIGATION_SUMMARY".equals(status)) {
                complaint.setInvestigationSummary(inspectorNotes);
            } else if (in(status, "FINAL_DECISION", "RESOLVED")) {
                complaint.setFinalFinding(inspectorNotes);
            }
        }
        if (isTruthy(penaltyImposed)) {
            complaint.setPenaltyImposed(penaltyImposed);
        }
        if (parsedRewardAmount != null) {
            double fineAmount = parsedFineAmount != null
                    ? parsedFineAmount : parsedRewardAmount * 4.0;
            complaint.setFineAmount(fineAmount);
            complaint.setRewardAmount(round(fineAmount * 0.25, 2));
            if ("RESOLVED".equals(status)) {
                complaint.setRewardStatus("READY_FOR_COLLECTION");
                if (isFalsy(complaint.getPaymentReference())) {
                    complaint.setPaymentReference(paymentReference(complaint));
                }
            }
        }
        complaint.setAssignedOfficerName(user.getFullName());
        complaint.setAssignedOfficerId(user.getId());
        complaint.setPendingOfficerName(null);
        complaint.setPendingOfficerId(null);
        addTimeline(complaint, user, complaint.getStatus(),
                firstTruthy(note, inspectorNotes,
                        "Status updated to " + complaint.getStatus()
                                + " by DNCRP Authority " + user.getFullName() + "."));
    }

    private ShopReputation findComplaintShop(ConsumerComplaint complaint) {
        ShopReputation shop = null;
        if (!isFalsy(complaint.getTradeLicenseOrBIN())) {
            shop = shopRepository.findAll().stream()
                    .filter(candidate -> Objects.equals(
                            candidate.getTradeLicenseOrBIN(), complaint.getTradeLicenseOrBIN()))
                    .findFirst().orElse(null);
        }
        if (shop == null) {
            String shopName = complaint.getShopName();
            shop = shopRepository.findAll().stream()
                    .filter(candidate -> sqlIlikeExact(candidate.getShopName(), shopName))
                    .findFirst().orElse(null);
        }
        return shop;
    }

    private void sendStatusNotification(
            ConsumerComplaint complaint, String inspectorNotes, String penaltyImposed, String note) {
        String message;
        if ("RESOLVED".equals(complaint.getStatus())) {
            double reward = complaint.getRewardAmount() == null ? 0.0 : complaint.getRewardAmount();
            message = "Final decision recorded. "
                    + firstTruthy(complaint.getFinalFinding(), inspectorNotes, note, "") + " "
                    + "Reward/compensation: ৳" + String.format(Locale.US, "%,.2f", reward)
                    + " to the citizen. Reward status: "
                    + firstTruthy(complaint.getRewardStatus(), "READY_FOR_COLLECTION")
                    + ". Payment reference: "
                    + firstTruthy(complaint.getPaymentReference(), "Pending assignment")
                    + ". Enforcement details: "
                    + firstTruthy(complaint.getPenaltyImposed(), "None awarded.");
            notificationService.createRewardNotification(complaint.getComplainantId(),
                    "Final Reward/Compensation Decision: " + complaint.getTrackingNumber(),
                    message, complaint.getId());
        } else {
            message = "Status updated to " + complaint.getStatus() + ".";
            notificationService.createComplaintNotification(complaint.getComplainantId(),
                    "Consumer Dispute Update: " + complaint.getTrackingNumber(),
                    message, complaint.getId());
        }
    }

    private boolean officerMatchesComplaint(User user, ConsumerComplaint complaint) {
        if (user == null || !"CONSUMER_RIGHTS".equals(user.getRole())) {
            return true;
        }
        if (!isFalsy(complaint.getAssignedOfficerId())
                && Objects.equals(complaint.getAssignedOfficerId(), user.getId())) {
            return true;
        }
        if (isTruthy(complaint.getAssignedOfficerName())
                && isTruthy(user.getFullName())
                && user.getFullName().strip().equalsIgnoreCase(
                        complaint.getAssignedOfficerName().strip())) {
            return true;
        }
        String designation = normalized(user.getDesignation());
        String officerDistrict = jurisdictionService.getConsumerOfficerDistrict(user);
        if (designation.equals(normalized(INTAKE))) {
            return !isFalsy(officerDistrict)
                    && jurisdictionService.isConsumerDistrictMatch(
                            officerDistrict, complaint.getShopDistrict());
        }
        if (isTruthy(officerDistrict)) {
            return jurisdictionService.isConsumerDistrictMatch(
                    officerDistrict, complaint.getShopDistrict());
        }
        String station = valueOrEmpty(user.getStationOrThana());
        return isTruthy(station) && jurisdictionService.isConsumerInJurisdiction(
                station, complaint.getShopThana(), complaint.getShopDistrict());
    }

    private static boolean isAssignedByIdOrName(User user, ConsumerComplaint complaint) {
        return Objects.equals(complaint.getAssignedOfficerId(), user.getId())
                || sameName(user.getFullName(), complaint.getAssignedOfficerName());
    }

    private static boolean sameName(String left, String right) {
        return isTruthy(left) && isTruthy(right) && left.strip().equalsIgnoreCase(right.strip());
    }

    private static boolean isTransitionCategory(String category) {
        return INTAKE.equals(category) || INVESTIGATION.equals(category) || ADJUDICATION.equals(category);
    }

    private static boolean isAllowedTransition(String category, String current, String target) {
        if (INTAKE.equals(category)) {
            return pair(current, target, "SUBMITTED", "UNDER_REVIEW")
                    || pair(current, target, "SUBMITTED", "REJECTED")
                    || pair(current, target, "UNDER_REVIEW", "REJECTED");
        }
        if (INVESTIGATION.equals(category)) {
            return pair(current, target, "UNDER_REVIEW", "INVESTIGATION")
                    || pair(current, target, "INVESTIGATION", "INVESTIGATION_SUMMARY");
        }
        return pair(current, target, "INVESTIGATION_SUMMARY", "ADJUDICATION_REVIEW")
                || pair(current, target, "INVESTIGATION_SUMMARY", "FINAL_DECISION")
                || pair(current, target, "ADJUDICATION_REVIEW", "FINAL_DECISION")
                || pair(current, target, "FINAL_DECISION", "RESOLVED");
    }

    private static boolean pair(String current, String target, String expectedCurrent, String expectedTarget) {
        return Objects.equals(expectedCurrent, current) && Objects.equals(expectedTarget, target);
    }

    private void addTimeline(
            ConsumerComplaint complaint, User user, String status, String note) {
        JsonNode existing = complaint.getTimeline();
        ArrayNode timeline = existing instanceof ArrayNode array
                ? array.deepCopy() : objectMapper.createArrayNode();
        ObjectNode item = objectMapper.createObjectNode();
        item.put("timestamp", ModelNormalizers.utcNowIso());
        if (status == null) item.putNull("status"); else item.put("status", status);
        if (note == null) item.putNull("note"); else item.put("note", note);
        if (user.getFullName() == null) item.putNull("officerName");
        else item.put("officerName", user.getFullName());
        timeline.add(item);
        complaint.setTimeline(timeline);
    }

    private static String nextRewardStatus(String currentStatus) {
        return switch (currentStatus) {
            case "FINE_COLLECTED" -> "REWARD_CALCULATED";
            case "REWARD_CALCULATED" -> "APPROVED";
            case "APPROVED" -> "READY_FOR_COLLECTION";
            case "READY_FOR_COLLECTION" -> "PAID";
            default -> null;
        };
    }

    private static String paymentReference(ConsumerComplaint complaint) {
        return "DNCRP-RWD-" + complaint.getTrackingNumber() + "-"
                + (System.currentTimeMillis() / 1000L);
    }

    private static String titleCaseStatus(String status) {
        StringBuilder result = new StringBuilder();
        for (String part : status.toLowerCase(Locale.ROOT).split("_")) {
            if (result.length() > 0) result.append(' ');
            if (!part.isEmpty()) {
                result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return result.toString();
    }

    private static Double nonNegativeNumber(Object value) {
        try {
            double parsed = value instanceof Boolean bool
                    ? bool ? 1.0 : 0.0
                    : Double.parseDouble(value.toString());
            return parsed >= 0.0 ? parsed : 0.0;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException(exception);
        }
    }

    private static double round(double value, int places) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return value;
        }
        return BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_EVEN).doubleValue();
    }

    private static boolean sqlIlikeContains(String value, String query) {
        return sqlIlike(value, "%" + query + "%");
    }

    private static boolean sqlIlikeExact(String value, String query) {
        return sqlIlike(value, query);
    }

    private static boolean sqlIlike(String value, String sqlPattern) {
        if (value == null || sqlPattern == null) return false;
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < sqlPattern.length(); i++) {
            char character = sqlPattern.charAt(i);
            if (character == '%') regex.append(".*");
            else if (character == '_') regex.append('.');
            else regex.append(Pattern.quote(String.valueOf(character)));
        }
        regex.append('$');
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(value).matches();
    }

    private static boolean isUnfiltered(String value) {
        return isFalsy(value) || "ALL".equals(value);
    }

    private static String normalized(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String valueOrDefault(String value, String defaultValue) {
        return isFalsy(value) ? defaultValue : value;
    }

    private static int numberOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static String stringValue(Object value) {
        return value == null ? null : value.toString();
    }

    private static boolean isFalsy(Object value) {
        if (value == null) return true;
        if (value instanceof Boolean bool) return !bool;
        if (value instanceof Number number) return number.doubleValue() == 0.0;
        if (value instanceof String string) return string.isEmpty();
        return false;
    }

    private static boolean isTruthy(Object value) {
        return !isFalsy(value);
    }

    private static boolean in(String value, String... options) {
        if (value == null) return false;
        for (String option : options) {
            if (Objects.equals(value, option)) return true;
        }
        return false;
    }

    private static String firstTruthy(String... candidates) {
        for (String candidate : candidates) {
            if (isTruthy(candidate)) return candidate;
        }
        return "";
    }

    private static Map<String, Object> linked(Object... pairs) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            result.put((String) pairs[i], pairs[i + 1]);
        }
        return result;
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(linked("error", message));
    }
}
