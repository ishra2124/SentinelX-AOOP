# Geographic and Jurisdiction Services

## Summary

Ported geocoding and jurisdiction behavior into Spring service classes. The JSON resource is generated from the Python dictionary literals and verified entry-for-entry: 73 district lookup keys (including aliases) and 672 thana keys. No build dependencies were added.

## Public APIs

### `GeocodingService`

- `public GeocodingService.Coordinates resolveCoordinates(String locationName, String thana, String district, Double latitude, Double longitude)`
- `public record Coordinates(double latitude, double longitude)`

### `JurisdictionService`

- `public String extractThanaKeyword(String stationOrThana)`
- `public List<User> findOfficersForStation(List<User> officers, String stationOrThana)`
- `public String determineSosStation(List<User> officers, String locationName, Double latitude, Double longitude, String citizenStation)`
- `public boolean isSameThana(String officerStation, String reportThana)`
- `public String getConsumerOfficerDistrict(User officer)`
- `public boolean isConsumerDistrictMatch(String districtA, String districtB)`
- `public boolean isConsumerInJurisdiction(String officerStation, String shopThana, String shopDistrict)`
- `public boolean isSosInPoliceJurisdiction(String officerStation, SOSRequest sos, List<User> officers)`
- `public boolean isSosInPoliceJurisdiction(String officerStation, String locationName, Double latitude, Double longitude, String assignedStation, List<User> officers)`
- `public boolean isOfficerInJurisdiction(String officerStation, String reportThana, String reportDistrict)`
- `public List<User> findOfficersForJurisdiction(List<User> officers, String thana, String district)`
- `public Coordinates getStationCenterCoordinates(String stationOrThana)`
- `public OfficerCredentials formatOfficerCredentials(User officer, String reportDistrict)`
- `public SuitabilityResult calculateOfficerSuitability(User officer, CrimeReport report, int activeCases)`
- `public double haversineDistanceKm(double latitude1, double longitude1, double latitude2, double longitude2)`
- `public String normalizeConsumerDistrict(String value)`
- `public ConsumerJurisdiction parseConsumerJurisdiction(String stationOrThana)`
- Records: `OfficerCredentials(String formalTitle, String badgeNumber)`, `SuitabilityResult(double score, List<String> rationale)`, `ConsumerJurisdiction(String thanaKeyword, String districtKeyword)`

All officer-selection APIs accept Java lists rather than database sessions.

## Changed Paths

- `spring-backend/src/main/java/bd/sentinelx/service/BangladeshGeoData.java`
- `spring-backend/src/main/java/bd/sentinelx/service/GeocodingService.java`
- `spring-backend/src/main/java/bd/sentinelx/service/JurisdictionService.java`
- `spring-backend/src/main/resources/bd/sentinelx/service/bangladesh-geo-data.json`
- `spring-backend/src/test/java/bd/sentinelx/service/GeocodingServiceTest.java`
- `spring-backend/src/test/java/bd/sentinelx/service/JurisdictionServiceTest.java`

## Upstream Artifacts Consumed

none — no dependency artifacts provided. The existing baseline summary was read for general rewrite context only.

## Evidence Mapping

none — no dependency artifacts provided.

## Test Results

- Command: `mvn -B '-Dmaven.main.skip=true' '-Dtest=GeocodingServiceTest,JurisdictionServiceTest' test` (Java 25.0.2 / Maven 3.9.15)
- Passed: 12
- Failed: 0
- Skipped: 0
- Changed main sources compiled separately with `javac --release 25`.
- Dataset parity check: all 73 district lookup entries and 672 thana entries match the Python source exactly.
- A normal Maven compile/test attempt is blocked by parse errors in the pre-existing, out-of-scope `ChatbotService.java` and `DemonstrationAIPredictionService.java` (`reached end of file while parsing`). They were not changed.

## Behavior Gaps

- `SOSRequest.getAssignedStation()` synthesizes `"Central Command HQ, Dhaka"` when its stored assignment is unset. The `SOSRequest` overload uses that getter; therefore, for an unrecognized non-generic location with no stored assignment, the synthesized value can be treated as explicit instead of reaching GPS-based dynamic selection. The overload accepting `assignedStation` supports exact source semantics when callers can supply the raw stored value (including `null`). No entity was changed because the requested scope was limited to the reusable services/resources and tests.
