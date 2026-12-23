package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import java.util.List;
import org.junit.jupiter.api.Test;

class JurisdictionServiceTest {

    private final JurisdictionService service = new JurisdictionService();

    @Test
    void extractsAndMatchesThanaKeywordsAcrossStationAliases() {
        assertEquals("Uttara", service.extractThanaKeyword("Uttara Police Station, Dhaka"));
        assertTrue(service.isSameThana("Gulshan / Banani, Dhaka", "Banani Thana"));
        assertFalse(service.isSameThana("Uttara, Dhaka", "Banani, Dhaka"));

        User uttara = officer("POLICE", "Uttara Police Station, Dhaka");
        User banani = officer("POLICE", "Banani Model Thana, Dhaka");
        User citizen = officer("CITIZEN", "Uttara, Dhaka");
        assertEquals(List.of(banani), service.findOfficersForStation(
                List.of(uttara, banani, citizen), "Banani, Dhaka"));
    }

    @Test
    void districtFallbackFindsPoliceOfficersOnlyWhenNoThanaMatchExists() {
        User central = officer("POLICE", "Dhaka Central Directorate");
        User other = officer("POLICE", "Kotwali, Chattogram");
        assertEquals(List.of(central), service.findOfficersForJurisdiction(
                List.of(central, other), "Uttara", "Dhaka"));
    }

    @Test
    void consumerDistrictAliasesAndLegacyOfficeFallbackAreResolved() {
        User assigned = officer("CONSUMER", "Consumer Office");
        assigned.setAssignedDistrict("Chittagong District");
        assertEquals("chattogram", service.getConsumerOfficerDistrict(assigned));
        assertTrue(service.isConsumerDistrictMatch("Chittagong", "Chattogram District"));

        User legacy = officer("CONSUMER", "Gulshan");
        assertEquals("dhaka", service.getConsumerOfficerDistrict(legacy));
    }

    @Test
    void consumerJurisdictionHonorsThanaAndDistrictAliasesAndHeadquarters() {
        assertTrue(service.isConsumerInJurisdiction("Kotwali, Chittagong", "Kotwali", "Chattogram"));
        assertFalse(service.isConsumerInJurisdiction("Kotwali, Chittagong", "Kotwali", "Sylhet"));
        assertTrue(service.isConsumerInJurisdiction(
                "Central Command HQ, Dhaka", "Teknaf", "Cox's Bazar"));
    }

    @Test
    void suitabilityScoreIncludesRankSpecializationWorkloadAndProximity() {
        User officer = officer("POLICE", "Uttara, Dhaka");
        officer.setFullName("Tanvir Ahmed");
        officer.setDesignation("SI");
        officer.setDepartment("Cyber Crime");

        CrimeReport report = new CrimeReport();
        report.setSeverity("HIGH");
        report.setCrimeType("CYBER_FRAUD");
        report.setThana("Uttara");

        JurisdictionService.SuitabilityResult result =
                service.calculateOfficerSuitability(officer, report, 2);

        assertEquals(170.0, result.score());
        assertEquals(4, result.rationale().size());
        assertTrue(result.rationale().contains(
                "Sub-Inspector authorized as primary Investigating Officer for serious crime"));
        assertTrue(result.rationale().contains("Direct Thana jurisdiction posting"));
    }

    @Test
    void sosStationSelectionUsesTextThenCitizenAndGpsFallbacks() {
        User uttara = officer("POLICE", "Uttara Police Station, Dhaka");
        User gulshan = officer("POLICE", "Gulshan Police Station, Dhaka");
        User banani = officer("POLICE", "Banani Police Station, Dhaka");
        List<User> officers = List.of(uttara, gulshan, banani);

        assertEquals("Uttara Police Station, Dhaka", service.determineSosStation(
                officers, "Near Uttara Sector 4", 23.7925, 90.415, "Banani, Dhaka"));
        assertEquals("Banani Police Station, Dhaka", service.determineSosStation(
                officers, "Current GPS Pinpoint", 23.7925, 90.415, "Banani, Dhaka"));
        assertEquals("Gulshan Police Station, Dhaka", service.determineSosStation(
                officers, "Unspecified location", 23.7925, 90.415, null));
        assertEquals("Citizen Station", service.determineSosStation(
                List.of(), "Unknown", null, null, "Citizen Station"));
    }

    @Test
    void sosJurisdictionHonorsAssignmentGenericGpsKnownThanaHeadquartersAndDynamicStation() {
        User uttara = officer("POLICE", "Uttara Police Station, Dhaka");
        User gulshan = officer("POLICE", "Gulshan Police Station, Dhaka");
        List<User> officers = List.of(uttara, gulshan);

        SOSRequest assigned = new SOSRequest();
        assigned.setLocationName("Unknown location");
        assigned.setAssignedStation("Uttara Police Station, Dhaka");
        assertTrue(service.isSosInPoliceJurisdiction(
                "Uttara Police Station, Dhaka", assigned, officers));
        assertFalse(service.isSosInPoliceJurisdiction(
                "Gulshan Police Station, Dhaka", assigned, officers));

        SOSRequest genericGps = new SOSRequest();
        genericGps.setLocationName("Current GPS Pinpoint");
        assertTrue(service.isSosInPoliceJurisdiction(
                "Gulshan Police Station, Dhaka", genericGps, officers));

        SOSRequest knownThana = new SOSRequest();
        knownThana.setLocationName("Uttara Sector 4");
        assertTrue(service.isSosInPoliceJurisdiction(
                "Uttara Police Station, Dhaka", knownThana, officers));
        assertFalse(service.isSosInPoliceJurisdiction(
                "Gulshan Police Station, Dhaka", knownThana, officers));

        SOSRequest dynamicGps = new SOSRequest();
        dynamicGps.setLocationName("");
        dynamicGps.setLatitude(23.7925);
        dynamicGps.setLongitude(90.415);
        assertTrue(service.isSosInPoliceJurisdiction(
                "Gulshan Police Station, Dhaka", dynamicGps, officers));
        assertFalse(service.isSosInPoliceJurisdiction(
                "Uttara Police Station, Dhaka", dynamicGps, officers));
        assertTrue(service.isSosInPoliceJurisdiction("Central Command HQ", dynamicGps, officers));
    }

    private static User officer(String role, String station) {
        User user = new User();
        user.setRole(role);
        user.setStationOrThana(station);
        user.setId("officer-1234");
        return user;
    }
}
