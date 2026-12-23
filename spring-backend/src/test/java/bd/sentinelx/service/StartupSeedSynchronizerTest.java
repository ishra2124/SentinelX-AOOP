package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bd.sentinelx.SentinelxApplication;
import bd.sentinelx.persistence.entity.BarcodeVerification;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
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
import java.util.List;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;

@SpringBootTest(
        classes = SentinelxApplication.class,
        properties = {
            "spring.flyway.enabled=false",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "spring.jpa.properties.hibernate.globally_quoted_identifiers=true",
            "spring.jpa.properties.hibernate.globally_quoted_identifiers_skip_column_definitions=true",
            "spring.jpa.hibernate.naming.physical-strategy=org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl"
        })
@Import(StartupSeedSynchronizerTest.H2Configuration.class)
@DirtiesContext
class StartupSeedSynchronizerTest {

    @Autowired
    private StartupSeedSynchronizer synchronizer;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CrimeReportRepository crimeReportRepository;

    @Autowired
    private EmergencyAlertRepository emergencyAlertRepository;

    @Autowired
    private SOSRequestRepository sosRequestRepository;

    @Autowired
    private ConsumerComplaintRepository consumerComplaintRepository;

    @Autowired
    private ShopReputationRepository shopReputationRepository;

    @Autowired
    private BarcodeVerificationRepository barcodeVerificationRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @BeforeEach
    void clearDatabase() {
        auditLogRepository.deleteAllInBatch();
        crimeReportRepository.deleteAllInBatch();
        sosRequestRepository.deleteAllInBatch();
        consumerComplaintRepository.deleteAllInBatch();
        emergencyAlertRepository.deleteAllInBatch();
        shopReputationRepository.deleteAllInBatch();
        barcodeVerificationRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void emptyDatabaseGetsAllCanonicalRecordsAndRepeatedRunsAreIdempotent() throws Exception {
        synchronizer.synchronize();

        assertSeedCounts();
        User seededUser = userRepository.findById("user-cit-1").orElseThrow();
        assertTrue(new BCryptPasswordEncoder().matches("demo1234", seededUser.getPasswordHash()));
        assertTrue(seededUser.getCreatedAt().endsWith("+00:00"));

        var report = crimeReportRepository.findById("rep-001").orElseThrow();
        assertEquals("CR-DHK-2026-0814", report.getCaseId());
        assertEquals("cctv_screenshot_snatching.jpg", report.getEvidence().get(0).get("fileName").asText());
        assertEquals(
                "Preliminary verification completed. Incident confirmed with physical evidence.",
                report.getInvestigationUpdates().get(0).get("note").asText());
        var complaint = consumerComplaintRepository.findById("comp-001").orElseThrow();
        assertEquals("DNCRP-DHK-2026-1049", complaint.getTrackingNumber());
        assertEquals("cash_memo_overcharging.jpg", complaint.getEvidence().get(0).get("fileName").asText());
        assertEquals(
                "Initial scrutiny confirmed evidence meets legal threshold. Handed over to Investigation Officer Tariqul Islam.",
                complaint.getTimeline().get(1).get("note").asText());
        assertEquals(
                "NutriGrow Stage 2 Baby Formula (900g)",
                barcodeVerificationRepository.findById("8901030491024").orElseThrow().getProductName());

        synchronizer.synchronize();

        assertSeedCounts();
    }

    @Test
    void populatedDatabaseOnlyAddsUsersAndUpsertsComplaintsAndBarcodes() {
        User existingConsumerRightsUser = user(
                "user-cr-1",
                "CUSTOM CR",
                "CUSTOMER_RIGHTS",
                "custom-cr@example.test",
                "+8801700000011",
                "Vatara HQ");
        existingConsumerRightsUser.setRole("CONSUMER_RIGHTS");
        existingConsumerRightsUser.setDesignation("Old designation");
        existingConsumerRightsUser.setDepartment("Old department");
        existingConsumerRightsUser.setAssignedDistrict(null);
        userRepository.saveAndFlush(existingConsumerRightsUser);

        User additionalConsumerRightsUser = user(
                "custom-cr",
                "Custom DNCRP User",
                "CONSUMER_RIGHTS",
                "custom-dncrp@example.test",
                "+8801700000012",
                "Vatara HQ");
        userRepository.saveAndFlush(additionalConsumerRightsUser);

        ConsumerComplaint existingComplaint = new ConsumerComplaint();
        existingComplaint.setId("comp-001");
        existingComplaint.setTrackingNumber("OLD-TRACKING");
        existingComplaint.setComplainantId("user-cr-1");
        existingComplaint.setComplainantName("Old Name");
        existingComplaint.setComplainantPhone("+8801700000011");
        existingComplaint.setShopName("Old Shop");
        existingComplaint.setShopAddress("Old Address");
        existingComplaint.setShopDistrict("Dhaka");
        existingComplaint.setShopThana("Uttara");
        existingComplaint.setProductName("Old Product");
        existingComplaint.setIssueType("OLD_ISSUE");
        existingComplaint.setDescription("Old complaint");
        consumerComplaintRepository.saveAndFlush(existingComplaint);

        BarcodeVerification existingBarcode = new BarcodeVerification();
        existingBarcode.setBarcode("8901030491024");
        existingBarcode.setProductName("Old product");
        existingBarcode.setCompanyName("Old company");
        existingBarcode.setBstiStandard("Old standard");
        existingBarcode.setMrp(1.0);
        barcodeVerificationRepository.saveAndFlush(existingBarcode);

        synchronizer.synchronize();

        assertEquals(15, userRepository.count());
        assertEquals(0, crimeReportRepository.count());
        assertEquals(0, emergencyAlertRepository.count());
        assertEquals(0, sosRequestRepository.count());
        assertEquals(0, shopReputationRepository.count());
        assertEquals(0, auditLogRepository.count());
        assertEquals(6, consumerComplaintRepository.count());
        assertEquals(16, barcodeVerificationRepository.count());

        User synchronizedConsumerRightsUser = userRepository.findById("user-cr-1").orElseThrow();
        assertEquals("CUSTOM CR", synchronizedConsumerRightsUser.getFullName());
        assertEquals("Complaint Intake Officer", synchronizedConsumerRightsUser.getDesignation());
        assertEquals(
                "Directorate of National Consumers Right Protection (DNCRP)",
                synchronizedConsumerRightsUser.getDepartment());
        assertEquals("Dhaka", synchronizedConsumerRightsUser.getAssignedDistrict());
        assertEquals(
                "Dhaka",
                userRepository.findById("custom-cr").orElseThrow().getAssignedDistrict());
        assertEquals(
                "Imported Baby Milk Formula (900g)",
                consumerComplaintRepository.findById("comp-001").orElseThrow().getProductName());
        assertEquals(
                "NutriGrow Stage 2 Baby Formula (900g)",
                barcodeVerificationRepository.findById("8901030491024").orElseThrow().getProductName());
    }

    @Test
    void startupCorrectionOnlyFillsMissingStationsOrRepairsDhanmondiMismatch() throws Exception {
        userRepository.saveAndFlush(user(
                "route-officer",
                "Dhanmondi Officer",
                "POLICE",
                "route-officer@example.test",
                "+8801700000021",
                "Dhanmondi Police Station, Dhaka"));
        userRepository.saveAndFlush(user(
                "route-citizen",
                "Routing Citizen",
                "CITIZEN",
                "route-citizen@example.test",
                "+8801700000022",
                "Dhaka"));

        SOSRequest missingStation = sos(
                "sos-missing-station", "Dhanmondi 27, Dhaka", null, "old unit");
        SOSRequest wrongDhanmondiStation = sos(
                "sos-wrong-dhanmondi", "Dhanmondi 27, Dhaka", "Gulshan Police Station, Dhaka", "old unit");
        SOSRequest unrelatedExplicitStation = sos(
                "sos-explicit", "Mirpur 10, Dhaka", "Gulshan Thana, Dhaka", "keep current unit");
        SOSRequest alreadyCorrectDhanmondiStation = sos(
                "sos-correct-dhanmondi", "Dhanmondi 27, Dhaka", "Dhanmondi Police Station, Dhaka", "keep unit");
        sosRequestRepository.saveAllAndFlush(List.of(
                missingStation,
                wrongDhanmondiStation,
                unrelatedExplicitStation,
                alreadyCorrectDhanmondiStation));

        synchronizer.synchronize();

        SOSRequest correctedMissing = sosRequestRepository.findById("sos-missing-station").orElseThrow();
        assertEquals("Dhanmondi Police Station, Dhaka", correctedMissing.getStoredAssignedStation());
        assertEquals("Awaiting Dispatch (Dhanmondi Station)", correctedMissing.getAssignedUnit());
        assertEquals(
                "Dhanmondi Police Station, Dhaka",
                sosRequestRepository.findById("sos-wrong-dhanmondi").orElseThrow().getStoredAssignedStation());
        SOSRequest unchangedExplicit = sosRequestRepository.findById("sos-explicit").orElseThrow();
        assertEquals("Gulshan Thana, Dhaka", unchangedExplicit.getStoredAssignedStation());
        assertEquals("keep current unit", unchangedExplicit.getAssignedUnit());
        SOSRequest unchangedCorrect = sosRequestRepository.findById("sos-correct-dhanmondi").orElseThrow();
        assertEquals("Dhanmondi Police Station, Dhaka", unchangedCorrect.getStoredAssignedStation());
        assertEquals("keep unit", unchangedCorrect.getAssignedUnit());
        assertFalse(correctedMissing.getAssignedStation().isBlank());
    }

    private void assertSeedCounts() {
        assertEquals(14, userRepository.count());
        assertEquals(12, crimeReportRepository.count());
        assertEquals(2, emergencyAlertRepository.count());
        assertEquals(3, sosRequestRepository.count());
        assertEquals(6, consumerComplaintRepository.count());
        assertEquals(4, shopReputationRepository.count());
        assertEquals(16, barcodeVerificationRepository.count());
        assertEquals(3, auditLogRepository.count());
    }

    private User user(String id, String name, String role, String email, String phone, String station) {
        User user = new User();
        user.setId(id);
        user.setNidNumber("TEST-" + id);
        user.setFullName(name);
        user.setEmail(email);
        user.setPhone(phone);
        user.setRole(role);
        user.setStationOrThana(station);
        user.setPasswordHash("test-password-hash");
        return user;
    }

    private SOSRequest sos(String id, String location, String assignedStation, String assignedUnit) {
        SOSRequest request = new SOSRequest();
        request.setId(id);
        request.setCitizenId("route-citizen");
        request.setCitizenName("Routing Citizen");
        request.setCitizenPhone("+8801700000022");
        request.setCitizenNID("TEST-route-citizen");
        request.setLocationName(location);
        request.setLatitude(23.7538);
        request.setLongitude(90.3756);
        request.setStatus("SOS_SENT");
        request.setAssignedStation(assignedStation);
        request.setAssignedUnit(assignedUnit);
        return request;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class H2Configuration {

        @Bean
        @Primary
        DataSource testDataSource() {
            JdbcDataSource dataSource = new JdbcDataSource();
            dataSource.setURL("jdbc:h2:mem:sentinelx-startup-seeding;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            dataSource.setUser("sa");
            return dataSource;
        }
    }
}
