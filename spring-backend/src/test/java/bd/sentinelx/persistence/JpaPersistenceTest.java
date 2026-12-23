package bd.sentinelx.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import bd.sentinelx.SentinelxApplication;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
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
@Import(JpaPersistenceTest.H2Configuration.class)
@DirtiesContext
class JpaPersistenceTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CrimeReportRepository crimeReportRepository;

    @Test
    void persistsEntitiesUsingCamelCaseColumnsAndTextJsonPayloads() {
        User user = new User();
        user.setId("persistence-test-user");
        user.setNidNumber("00000000000000000");
        user.setFullName("Persistence Test");
        user.setEmail("persistence@example.test");
        user.setPhone("+8801700000000");
        user.setRole("CITIZEN");
        user.setStationOrThana("Dhaka");
        user.setPasswordHash("test-hash");

        userRepository.saveAndFlush(user);
        User persistedUser = userRepository.findById(user.getId()).orElse(null);
        assertNotNull(persistedUser);
        assertNotNull(persistedUser.getCreatedAt());

        CrimeReport report = new CrimeReport();
        report.setId("persistence-test-report");
        report.setCaseId("CASE-PERSIST-1");
        report.setReporterId(user.getId());
        report.setReporterName(user.getFullName());
        report.setReporterPhone(user.getPhone());
        report.setReporterNID(user.getNidNumber());
        report.setCrimeType("THEFT");
        report.setTitle("Persistence smoke report");
        report.setDescription("Saved by the JPA integration test.");
        report.setLocationName("Dhaka");
        report.setDistrict("Dhaka");
        report.setThana("Uttara");
        report.setOccurredAt("2026-01-01T10:00:00+00:00");
        report.setEvidence(objectMapper().createArrayNode().add("photo.jpg"));

        crimeReportRepository.saveAndFlush(report);
        CrimeReport loaded = crimeReportRepository.findById(report.getId()).orElseThrow();

        assertEquals("CASE-PERSIST-1", loaded.getCaseId());
        assertEquals("photo.jpg", loaded.getEvidence().get(0).asText());
    }

    private static com.fasterxml.jackson.databind.ObjectMapper objectMapper() {
        return new com.fasterxml.jackson.databind.ObjectMapper();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class H2Configuration {

        @Bean
        @Primary
        DataSource testDataSource() {
            JdbcDataSource dataSource = new JdbcDataSource();
            dataSource.setURL("jdbc:h2:mem:sentinelx-persistence;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            dataSource.setUser("sa");
            return dataSource;
        }
    }
}
