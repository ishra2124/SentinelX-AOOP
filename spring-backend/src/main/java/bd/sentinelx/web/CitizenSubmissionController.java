package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.AuditService;
import bd.sentinelx.service.GeocodingService;
import bd.sentinelx.service.JurisdictionService;
import bd.sentinelx.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Comparator;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/citizen")
public class CitizenSubmissionController {

    private static final Logger LOGGER = Logger.getLogger(CitizenSubmissionController.class.getName());
    private static final String[] ALLOWED_ROLES = {"CITIZEN", "POLICE", "CONSUMER_RIGHTS", "ADMIN"};

    private final AuthContext authContext;
    private final CrimeReportRepository crimeReportRepository;
    private final ConsumerComplaintRepository consumerComplaintRepository;
    private final SOSRequestRepository sosRequestRepository;
    private final UserRepository userRepository;
    private final GeocodingService geocodingService;
    private final JurisdictionService jurisdictionService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final HttpServletRequest request;

    public CitizenSubmissionController(
            AuthContext authContext,
            CrimeReportRepository crimeReportRepository,
            ConsumerComplaintRepository consumerComplaintRepository,
            SOSRequestRepository sosRequestRepository,
            UserRepository userRepository,
            GeocodingService geocodingService,
            JurisdictionService jurisdictionService,
            NotificationService notificationService,
            AuditService auditService,
            ObjectMapper objectMapper,
            HttpServletRequest request) {
        this.authContext = authContext;
        this.crimeReportRepository = crimeReportRepository;
        this.consumerComplaintRepository = consumerComplaintRepository;
        this.sosRequestRepository = sosRequestRepository;
        this.userRepository = userRepository;
        this.geocodingService = geocodingService;
        this.jurisdictionService = jurisdictionService;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.request = request;
    }

    @PostMapping("/reports")
    public ResponseEntity<Map<String, Object>> submitCrimeReport(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> data = body == null ? Map.of() : body;
        String crimeType = stringValue(data.get("crimeType"));
        String title = stringValue(data.get("title"));
        String description = stringValue(data.get("description"));
        String locationName = stringValue(data.get("locationName"));
        String district = stringValue(data.get("district"));
        String thana = stringValue(data.get("thana"));
        if (isFalsy(crimeType) || isFalsy(title) || isFalsy(description) || isFalsy(locationName)
                || isFalsy(district) || isFalsy(thana)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Please provide all mandatory crime incident details."));
        }

        String reportId = "rep-" + System.currentTimeMillis();
        String caseId = "CR-" + district.substring(0, Math.min(3, district.length())).toUpperCase(Locale.ROOT)
                + "-" + LocalDate.now().getYear() + "-"
                + ThreadLocalRandom.current().nextInt(1000, 10000);
        String now = ModelNormalizers.utcNowIso();
        GeocodingService.Coordinates coordinates = geocodingService.resolveCoordinates(
                locationName,
                stringValue(data.get("thana")),
                stringValue(data.get("district")),
                asDouble(data.get("latitude")),
                asDouble(data.get("longitude")));

        CrimeReport report = new CrimeReport();
        report.setId(reportId);
        report.setCaseId(caseId);
        report.setReporterId(user.getId());
        report.setReporterName(user.getFullName());
        report.setReporterPhone(user.getPhone());
        report.setReporterNID(user.getNidNumber());
        report.setRequestConfidentiality(isTruthy(data.get("requestConfidentiality")));
        report.setCrimeType(crimeType);
        report.setTitle(title.trim());
        report.setDescription(description.trim());
        report.setLocationName(locationName.trim());
        report.setDistrict(district.trim());
        report.setThana(thana.trim());
        report.setLatitude(coordinates.latitude());
        report.setLongitude(coordinates.longitude());
        report.setOccurredAt(isTruthy(data.get("occurredAt")) ? stringValue(data.get("occurredAt")) : now);
        report.setSubmittedAt(now);
        report.setSeverity(data.containsKey("severity") ? stringValue(data.get("severity")) : "MEDIUM");
        report.setStatus("SUBMITTED");
        report.setEvidence(jsonValue(data.containsKey("evidence") ? data.get("evidence") : List.of()));
        ObjectNode initialUpdate = objectMapper.createObjectNode();
        initialUpdate.put("id", "inv-" + System.currentTimeMillis());
        initialUpdate.put("timestamp", now);
        initialUpdate.put("officerName", "System Automatic Ingestion");
        initialUpdate.put("status", "SUBMITTED");
        initialUpdate.put("note", "Report officially lodged into National Public Safety Registry. "
                + "Awaiting police preliminary review.");
        report.setInvestigationUpdates(objectMapper.createArrayNode().add(initialUpdate));
        report = crimeReportRepository.save(report);

        List<User> thanaOfficers = jurisdictionService.findOfficersForStation(
                userRepository.findAll().stream().filter(officer -> "POLICE".equals(officer.getRole())).toList(),
                report.getThana());
        notificationService.notifyPoliceThana(
                thanaOfficers,
                "New Thana Queue Case (" + caseId + ")",
                "A new crime report \"" + title + "\" was added to the shared " + thana
                        + " queue. Any officer at this Thana may accept, reject, or reassign it.",
                reportId);
        notificationService.createCaseNotification(
                user.getId(),
                "Crime Report Lodged (" + caseId + ")",
                "Your report \"" + title + "\" has been registered with status SUBMITTED and placed in "
                        + "the shared " + thana + " Police Station queue. Tracking case ID is " + caseId + ".",
                reportId);
        auditService.log(
                user.getId(),
                user.getFullName(),
                user.getRole(),
                "LODGE_CRIME_REPORT",
                caseId,
                "Crime report [" + crimeType + "] lodged in " + thana + ", " + district + ". Notified "
                        + thanaOfficers.size() + " Thana officer(s); awaiting officer acceptance.",
                "SUCCESS",
                reportId,
                request.getRemoteAddr());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("report", report);
        response.put("assignedOfficer", null);
        response.put("message", "Report successfully submitted to the shared "
                + thana + " Police Station queue.");
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/sos")
    public ResponseEntity<Map<String, Object>> triggerSos(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> data = body == null ? Map.of() : body;
        String locationName = stringValue(data.get("locationName"));
        String preferredStation = isTruthy(data.get("assignedStation"))
                ? stringValue(data.get("assignedStation"))
                : user.getStationOrThana();
        GeocodingService.Coordinates coordinates = geocodingService.resolveCoordinates(
                locationName,
                null,
                null,
                asDouble(data.get("latitude")),
                asDouble(data.get("longitude")));
        String location = isTruthy(data.get("locationName"))
                ? locationName
                : "Current GPS Pinpoint Location";

        String citizenId;
        String citizenName;
        String citizenPhone;
        String citizenNid;
        boolean useLatestCitizen = !"CITIZEN".equals(user.getRole())
                && (!isTruthy(data.get("citizenName"))
                        || stringValue(data.get("citizenName")).trim()
                                .equalsIgnoreCase(user.getFullName() == null ? "" : user.getFullName().trim()));
        if (useLatestCitizen) {
            User latestCitizen = userRepository.findAll().stream()
                    .filter(candidate -> "CITIZEN".equals(candidate.getRole()))
                    .max(Comparator.comparing(User::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .orElse(null);
            if (latestCitizen != null) {
                citizenId = latestCitizen.getId();
                citizenName = latestCitizen.getFullName();
                citizenPhone = latestCitizen.getPhone();
                citizenNid = latestCitizen.getNidNumber();
            } else {
                citizenId = isTruthy(data.get("citizenId"))
                        ? stringValue(data.get("citizenId"))
                        : "citizen-offline";
                citizenName = "Kamrul Hassan";
                citizenPhone = "+8801301711304";
                citizenNid = "1992269201";
            }
        } else {
            citizenId = isTruthy(data.get("citizenId")) ? stringValue(data.get("citizenId")) : user.getId();
            citizenName = isTruthy(data.get("citizenName"))
                    ? stringValue(data.get("citizenName"))
                    : user.getFullName();
            citizenPhone = isTruthy(data.get("citizenPhone"))
                    ? stringValue(data.get("citizenPhone"))
                    : user.getPhone();
            citizenNid = isTruthy(data.get("citizenNID"))
                    ? stringValue(data.get("citizenNID"))
                    : user.getNidNumber();
        }

        List<User> policeOfficers = userRepository.findAll().stream()
                .filter(officer -> "POLICE".equals(officer.getRole()))
                .toList();
        String coveringStation = jurisdictionService.determineSosStation(
                policeOfficers, location, coordinates.latitude(), coordinates.longitude(), preferredStation);
        String stationKeyword = jurisdictionService.extractThanaKeyword(coveringStation);

        SOSRequest sos = new SOSRequest();
        sos.setId("sos-" + System.currentTimeMillis());
        sos.setCitizenId(citizenId);
        sos.setCitizenName(citizenName);
        sos.setCitizenPhone(citizenPhone);
        sos.setCitizenNID(citizenNid);
        sos.setLocationName(location);
        sos.setLatitude(coordinates.latitude());
        sos.setLongitude(coordinates.longitude());
        sos.setStatus("SOS_SENT");
        sos.setCreatedAt(ModelNormalizers.utcNowIso());
        sos.setAssignedStation(coveringStation);
        sos.setAssignedUnit("Awaiting Dispatch (" + stationKeyword + " Station)");
        sos = sosRequestRepository.save(sos);

        List<User> targetOfficers = jurisdictionService.findOfficersForStation(policeOfficers, coveringStation);
        try {
            for (User officer : targetOfficers) {
                notificationService.createSosNotification(
                        officer.getId(),
                        "🚨 SOS BEACON IN YOUR JURISDICTION",
                        "Emergency distress beacon triggered at [" + location
                                + "]. Assigned to your station (" + coveringStation + ").",
                        sos.getId());
            }
        } catch (DataAccessException exception) {
            LOGGER.log(Level.WARNING, "Could not notify every police officer assigned to the SOS station.", exception);
        }
        notificationService.createSosNotification(
                user.getId(),
                "🚨 EMERGENCY SOS BROADCAST ACTIVE",
                "Your distress signal has been routed to " + coveringStation + ". Police units are alerted.",
                sos.getId());
        auditService.log(
                user.getId(),
                user.getFullName(),
                user.getRole(),
                "EMERGENCY_SOS_TRIGGERED",
                "SOS_DISPATCH",
                "Distress beacon triggered at [" + sos.getLocationName() + " - Lat: " + sos.getLatitude()
                        + ", Lng: " + sos.getLongitude() + "] assigned to [" + coveringStation + "].",
                "SUCCESS",
                sos.getId(),
                request.getRemoteAddr());

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "sos", sos,
                "message", "Emergency SOS transmitted to " + coveringStation + " Dispatch."));
    }

    @PostMapping("/complaints")
    public ResponseEntity<Map<String, Object>> submitConsumerComplaint(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> data = body == null ? Map.of() : body;
        String shopName = stringValue(data.get("shopName"));
        String shopAddress = stringValue(data.get("shopAddress"));
        String shopDistrict = stringValue(data.get("shopDistrict"));
        String shopThana = stringValue(data.get("shopThana"));
        String productName = stringValue(data.get("productName"));
        String issueType = stringValue(data.get("issueType"));
        String description = stringValue(data.get("description"));
        if (isFalsy(shopName) || isFalsy(shopDistrict) || isFalsy(shopThana)
                || isFalsy(productName) || isFalsy(issueType) || isFalsy(description)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Please provide shop details, product name, issue type, and description."));
        }

        String now = ModelNormalizers.utcNowIso();
        String complaintId = "comp-" + System.currentTimeMillis();
        String trackingNumber = "DNCRP-"
                + shopDistrict.substring(0, Math.min(3, shopDistrict.length())).toUpperCase(Locale.ROOT)
                + "-" + LocalDate.now().getYear() + "-"
                + ThreadLocalRandom.current().nextInt(1000, 10000);
        ConsumerComplaint complaint = new ConsumerComplaint();
        complaint.setId(complaintId);
        complaint.setTrackingNumber(trackingNumber);
        complaint.setComplainantId(user.getId());
        complaint.setComplainantName(user.getFullName());
        complaint.setComplainantPhone(user.getPhone());
        complaint.setShopName(shopName.trim());
        complaint.setShopAddress(isTruthy(data.get("shopAddress"))
                ? shopAddress.trim()
                : shopThana + ", " + shopDistrict);
        complaint.setShopDistrict(shopDistrict.trim());
        complaint.setShopThana(shopThana.trim());
        complaint.setTradeLicenseOrBIN(isTruthy(data.get("tradeLicenseOrBIN"))
                ? stringValue(data.get("tradeLicenseOrBIN")).trim()
                : null);
        complaint.setProductName(productName.trim());
        complaint.setBrandName(optionalTrimmed(data.get("brandName")));
        complaint.setBarcode(optionalTrimmed(data.get("barcode")));
        complaint.setBatchNumber(optionalTrimmed(data.get("batchNumber")));
        complaint.setIssueType(issueType);
        if ("PRICE_GOUGING".equals(issueType)) {
            complaint.setPricePaid(asDouble(data.get("pricePaid")));
            complaint.setMrp(asDouble(data.get("mrp")));
        }
        complaint.setDescription(description.trim());
        complaint.setSubmittedAt(now);
        complaint.setStatus("SUBMITTED");
        complaint.setWorkflowQueue("INTAKE");
        complaint.setEvidence(jsonValue(data.containsKey("evidence") ? data.get("evidence") : List.of()));
        ObjectNode initialTimeline = objectMapper.createObjectNode();
        initialTimeline.put("timestamp", now);
        initialTimeline.put("status", "SUBMITTED");
        initialTimeline.put("note", "Consumer grievance registered. Awaiting DNCRP officer assignment.");
        complaint.setTimeline(objectMapper.createArrayNode().add(initialTimeline));
        complaint = consumerComplaintRepository.save(complaint);

        List<User> intakeOfficers = userRepository.findAll().stream()
                .filter(officer -> "CONSUMER_RIGHTS".equals(officer.getRole()))
                .filter(officer -> "complaint intake officer".equalsIgnoreCase(
                        officer.getDesignation() == null ? "" : officer.getDesignation().trim()))
                .filter(officer -> {
                    String assignedDistrict = jurisdictionService.getConsumerOfficerDistrict(officer);
                    return assignedDistrict.isBlank()
                            || jurisdictionService.isConsumerDistrictMatch(assignedDistrict, shopDistrict);
                })
                .toList();
        notificationService.createComplaintNotification(
                user.getId(),
                "Complaint Registered: " + trackingNumber,
                "Your complaint regarding " + shopName + " has been received by the Consumer Rights Directorate.",
                complaintId);
        for (User officer : intakeOfficers) {
            notificationService.createComplaintNotification(
                    officer.getId(),
                    "New DNCRP Dispute: " + trackingNumber,
                    "A citizen submitted a new dispute against " + shopName
                            + ". Complaint Intake review is required.",
                    complaintId);
        }
        auditService.log(
                user.getId(),
                user.getFullName(),
                user.getRole(),
                "LODGE_CONSUMER_COMPLAINT",
                trackingNumber,
                "Consumer complaint filed against [" + shopName + "] for [" + issueType + "].",
                "SUCCESS",
                complaintId,
                request.getRemoteAddr());

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "complaint", complaint,
                "message", "Consumer complaint submitted to Directorate of National Consumers Right Protection (DNCRP)."));
    }

    private JsonNode jsonValue(Object value) {
        return value == null ? objectMapper.createArrayNode() : objectMapper.valueToTree(value);
    }

    private static String stringValue(Object value) {
        return value == null ? null : value.toString();
    }

    private static Double asDouble(Object value) {
        return value == null ? null : Double.valueOf(value.toString());
    }

    private static boolean isFalsy(Object value) {
        if (value == null) return true;
        if (value instanceof Boolean bool) return !bool;
        if (value instanceof Number number) return number.doubleValue() == 0.0;
        if (value instanceof String string) return string.isEmpty();
        if (value instanceof List<?> list) return list.isEmpty();
        if (value instanceof Map<?, ?> map) return map.isEmpty();
        return false;
    }

    private static boolean isTruthy(Object value) {
        return !isFalsy(value);
    }

    private static String optionalTrimmed(Object value) {
        return isTruthy(value) ? stringValue(value).trim() : null;
    }
}
