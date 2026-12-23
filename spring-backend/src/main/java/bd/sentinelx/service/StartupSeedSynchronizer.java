package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.AuditLog;
import bd.sentinelx.persistence.entity.BarcodeVerification;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.EmergencyAlert;
import bd.sentinelx.persistence.entity.ShopReputation;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.AuditLogRepository;
import bd.sentinelx.persistence.repository.BarcodeVerificationRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.EmergencyAlertRepository;
import bd.sentinelx.persistence.repository.ShopReputationRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Synchronizes the canonical demonstration records and repairs SOS station assignments
 * after Flyway has prepared the persistence schema.
 */
@Component
public class StartupSeedSynchronizer implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(StartupSeedSynchronizer.class);
    private static final String SEED_RESOURCE = "bd/sentinelx/service/seed-data.json";
    private static final String DEMO_PASSWORD_MARKER = "__DEMO_PASSWORD_BCRYPT__";
    private static final Pattern TIME_MARKER = Pattern.compile("__TIME__(-?\\d+)__");
    private static final DateTimeFormatter PYTHON_DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss", Locale.ROOT);

    private final UserRepository userRepository;
    private final CrimeReportRepository crimeReportRepository;
    private final EmergencyAlertRepository emergencyAlertRepository;
    private final SOSRequestRepository sosRequestRepository;
    private final ConsumerComplaintRepository consumerComplaintRepository;
    private final ShopReputationRepository shopReputationRepository;
    private final BarcodeVerificationRepository barcodeVerificationRepository;
    private final AuditLogRepository auditLogRepository;
    private final JurisdictionService jurisdictionService;
    private final ObjectMapper objectMapper;

    public StartupSeedSynchronizer(
            UserRepository userRepository,
            CrimeReportRepository crimeReportRepository,
            EmergencyAlertRepository emergencyAlertRepository,
            SOSRequestRepository sosRequestRepository,
            ConsumerComplaintRepository consumerComplaintRepository,
            ShopReputationRepository shopReputationRepository,
            BarcodeVerificationRepository barcodeVerificationRepository,
            AuditLogRepository auditLogRepository,
            JurisdictionService jurisdictionService,
            ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.crimeReportRepository = crimeReportRepository;
        this.emergencyAlertRepository = emergencyAlertRepository;
        this.sosRequestRepository = sosRequestRepository;
        this.consumerComplaintRepository = consumerComplaintRepository;
        this.shopReputationRepository = shopReputationRepository;
        this.barcodeVerificationRepository = barcodeVerificationRepository;
        this.auditLogRepository = auditLogRepository;
        this.jurisdictionService = jurisdictionService;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        synchronize();
    }

    @Transactional
    public void synchronize() {
        SeedRecords records = loadSeedRecords();
        if (userRepository.count() == 0) {
            seedEmptyDatabase(records);
        } else {
            synchronizePopulatedDatabase(records);
        }
        correctSosAssignments();
    }

    private void seedEmptyDatabase(SeedRecords records) {
        userRepository.saveAll(records.users());
        crimeReportRepository.saveAll(records.reports());
        emergencyAlertRepository.saveAll(records.alerts());
        sosRequestRepository.saveAll(records.sosRequests());
        consumerComplaintRepository.saveAll(records.complaints());
        shopReputationRepository.saveAll(records.shops());
        barcodeVerificationRepository.saveAll(records.barcodes());
        auditLogRepository.saveAll(records.auditLogs());
        LOGGER.info("Seeded canonical demonstration records into an empty database.");
    }

    private void synchronizePopulatedDatabase(SeedRecords records) {
        for (User seedUser : records.users()) {
            User existing = userRepository.findById(seedUser.getId()).orElse(null);
            if (existing == null) {
                userRepository.save(seedUser);
            } else if ("CONSUMER_RIGHTS".equals(seedUser.getRole())) {
                existing.setDesignation(seedUser.getDesignation());
                existing.setAssignedDistrict(
                        seedUser.getAssignedDistrict() == null || seedUser.getAssignedDistrict().isEmpty()
                                ? "Dhaka"
                                : seedUser.getAssignedDistrict());
                existing.setDepartment(seedUser.getDepartment());
                userRepository.save(existing);
            }
        }

        for (User consumerRightsUser : userRepository.findAll()) {
            if ("CONSUMER_RIGHTS".equals(consumerRightsUser.getRole())
                    && isEmpty(consumerRightsUser.getAssignedDistrict())
                    && belongsToDhakaConsumerDistrict(consumerRightsUser.getStationOrThana())) {
                consumerRightsUser.setAssignedDistrict("Dhaka");
                userRepository.save(consumerRightsUser);
            }
        }

        // The populated-database branch intentionally synchronizes only these two catalogs.
        consumerComplaintRepository.saveAll(records.complaints());
        barcodeVerificationRepository.saveAll(records.barcodes());
    }

    private void correctSosAssignments() {
        List<User> officers = userRepository.findAll();
        int correctedCount = 0;
        for (SOSRequest request : sosRequestRepository.findAll()) {
            String locationName = request.getLocationName();
            String storedStation = request.getStoredAssignedStation();
            String loweredLocation = locationName == null ? "" : locationName.toLowerCase(Locale.ROOT);
            String loweredStation = storedStation == null ? "" : storedStation.toLowerCase(Locale.ROOT);

            if (isFalsy(storedStation)
                    || (loweredLocation.contains("dhanmondi") && !loweredStation.contains("dhanmondi"))) {
                String correctedStation = jurisdictionService.determineSosStation(
                        officers,
                        locationName,
                        request.getLatitude() == null ? 0.0 : request.getLatitude(),
                        request.getLongitude() == null ? 0.0 : request.getLongitude(),
                        null);
                request.setAssignedStation(correctedStation);
                request.setAssignedUnit(
                        "Awaiting Dispatch (" + jurisdictionService.extractThanaKeyword(correctedStation)
                                + " Station)");
                sosRequestRepository.save(request);
                correctedCount++;
            }
        }
        if (correctedCount > 0) {
            LOGGER.info("Auto-corrected station routing for {} SOS records.", correctedCount);
        }
    }

    private SeedRecords loadSeedRecords() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        String demoPasswordHash = new BCryptPasswordEncoder(8).encode("demo1234");
        try (InputStream input = new ClassPathResource(SEED_RESOURCE).getInputStream()) {
            JsonNode root = objectMapper.readTree(input);
            replaceMarkers(root, now, demoPasswordHash);
            return new SeedRecords(
                    readRecords(root, "users", User.class),
                    readRecords(root, "reports", CrimeReport.class),
                    readRecords(root, "alerts", EmergencyAlert.class),
                    readRecords(root, "sos_requests", SOSRequest.class),
                    readRecords(root, "complaints", ConsumerComplaint.class),
                    readRecords(root, "shops", ShopReputation.class),
                    readRecords(root, "barcodes", BarcodeVerification.class),
                    readRecords(root, "audit_logs", AuditLog.class));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to load canonical startup seed records.", exception);
        }
    }

    private <T> List<T> readRecords(JsonNode root, String category, Class<T> recordType) throws IOException {
        List<T> records = new ArrayList<>();
        for (JsonNode node : root.path(category)) {
            T record = objectMapper.treeToValue(node, recordType);
            if (record instanceof User user) {
                user.setPasswordHash(node.path("passwordHash").asText());
            } else if (record instanceof SOSRequest request) {
                request.setAssignedStation(node.path("assignedStation").asText(null));
                request.setAssignedUnit(node.path("assignedUnit").asText(null));
            }
            records.add(record);
        }
        return records;
    }

    private void replaceMarkers(JsonNode node, OffsetDateTime now, String demoPasswordHash) {
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                JsonNode value = field.getValue();
                replaceMarkers(value, now, demoPasswordHash);
                if (value.isTextual()) {
                    String text = value.asText();
                    if (DEMO_PASSWORD_MARKER.equals(text)) {
                        object.put(field.getKey(), demoPasswordHash);
                    } else {
                        Matcher matcher = TIME_MARKER.matcher(text);
                        if (matcher.matches()) {
                            object.put(field.getKey(), pythonIsoFormat(now.plusSeconds(Long.parseLong(matcher.group(1)))));
                        }
                    }
                }
            }
        } else if (node.isArray()) {
            for (int index = 0; index < node.size(); index++) {
                JsonNode value = node.get(index);
                replaceMarkers(value, now, demoPasswordHash);
                if (value.isTextual()) {
                    String text = value.asText();
                    if (DEMO_PASSWORD_MARKER.equals(text)) {
                        ((com.fasterxml.jackson.databind.node.ArrayNode) node).set(index,
                                objectMapper.getNodeFactory().textNode(demoPasswordHash));
                    } else {
                        Matcher matcher = TIME_MARKER.matcher(text);
                        if (matcher.matches()) {
                            ((com.fasterxml.jackson.databind.node.ArrayNode) node).set(index,
                                    objectMapper.getNodeFactory().textNode(
                                            pythonIsoFormat(now.plusSeconds(Long.parseLong(matcher.group(1))))));
                        }
                    }
                }
            }
        }
    }

    private String pythonIsoFormat(OffsetDateTime value) {
        OffsetDateTime utc = value.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        String formatted = PYTHON_DATE_FORMAT.format(utc);
        int micros = utc.getNano() / 1_000;
        if (micros != 0) {
            formatted += "." + String.format(Locale.ROOT, "%06d", micros);
        }
        return formatted + "+00:00";
    }

    private boolean belongsToDhakaConsumerDistrict(String stationOrThana) {
        String station = stationOrThana == null ? "" : stationOrThana.toLowerCase(Locale.ROOT);
        return List.of("dhaka", "vatara", "hq", "central", "uttara", "gulshan", "dhanmondi", "mirpur", "motijheel")
                .stream()
                .anyMatch(station::contains);
    }

    private boolean isFalsy(String value) {
        return value == null || value.isEmpty();
    }

    private boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    private record SeedRecords(
            List<User> users,
            List<CrimeReport> reports,
            List<EmergencyAlert> alerts,
            List<SOSRequest> sosRequests,
            List<ConsumerComplaint> complaints,
            List<ShopReputation> shops,
            List<BarcodeVerification> barcodes,
            List<AuditLog> auditLogs) {
    }
}
