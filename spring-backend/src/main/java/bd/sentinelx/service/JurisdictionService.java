package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.service.GeocodingService.Coordinates;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class JurisdictionService {

    public static final List<String> DUTY_OFFICER_NAMES = List.of(
            "SI Tanvir Ahmed",
            "SI Mahbubur Rahman",
            "SI Masud Rana",
            "SI Faruq Hossain",
            "SI Shahadat Hossain",
            "SI Zahirul Islam");

    private static final Pattern THANA_KEYWORD_SUFFIX = Pattern.compile(
            "(?i)\\s*(police\\s*station|model\\s*thana|thana|upazila|ps|outpost|phari|"
                    + "investigation\\s*centre|division|district)\\b");
    private static final Pattern NON_ASCII_LETTERS = Pattern.compile("[^A-Za-z]");
    private static final Pattern NON_DISTRICT_CHARACTERS = Pattern.compile("[^a-z0-9]+");
    private static final Pattern CONSUMER_DISTRICT_LABELS =
            Pattern.compile("(?i)\\s*(district|division)\\b");
    private static final Pattern MULTIPLE_SPACES = Pattern.compile("\\s+");
    private static final List<String> BANGLADESH_DISTRICTS = List.of(
            "dhaka", "chattogram", "chittagong", "sylhet", "rajshahi", "khulna",
            "barishal", "barisal", "rangpur", "mymensingh", "cumilla", "comilla",
            "gazipur", "narayanganj", "bogura", "bogra", "cox's bazar", "jashore",
            "jessore", "feni", "brahmanbaria", "tangail", "dinajpur", "kushtia");
    private static final Map<String, Coordinates> KNOWN_STATION_COORDINATES = stationCoordinates();
    private static final Map<String, String> CONSUMER_DISTRICT_ALIASES = consumerDistrictAliases();

    public String extractThanaKeyword(String stationOrThana) {
        if (stationOrThana == null || stationOrThana.isEmpty()) {
            return "";
        }
        String firstPart = stationOrThana.split(",", -1)[0].trim();
        String cleaned = THANA_KEYWORD_SUFFIX.matcher(firstPart).replaceAll("").trim();
        return cleaned.isEmpty() ? firstPart : cleaned;
    }

    public List<User> findOfficersForStation(List<User> officers, String stationOrThana) {
        Set<String> reportThanaNames = thanaNames(stationOrThana);
        if (reportThanaNames.isEmpty() || officers == null) {
            return List.of();
        }
        return officers.stream()
                .filter(JurisdictionService::isPoliceOfficer)
                .filter(officer -> !Collections.disjoint(reportThanaNames, thanaNames(officer.getStationOrThana())))
                .toList();
    }

    public String determineSosStation(
            List<User> officers,
            String locationName,
            Double latitude,
            Double longitude,
            String citizenStation) {
        List<String> registeredStations = registeredStations(officers);
        if (registeredStations.isEmpty()) {
            return citizenStation == null || citizenStation.isEmpty()
                    ? "Central Command HQ, Dhaka"
                    : citizenStation;
        }

        String cleanLocation = lower(locationName);

        // 1. Match the location text against registered station keywords.
        for (String station : registeredStations) {
            String keyword = lower(extractThanaKeyword(station));
            for (String part : splitStationParts(keyword)) {
                if (part.length() >= 3 && cleanLocation.contains(part)) {
                    return station;
                }
            }
        }

        // 2. Prefer a named known thana, even if no registered officer is currently posted there.
        for (Map.Entry<String, Coordinates> entry : KNOWN_STATION_COORDINATES.entrySet()) {
            String thana = entry.getKey();
            if (cleanLocation.contains(thana)) {
                for (String station : registeredStations) {
                    if (lower(station).contains(thana)) {
                        return station;
                    }
                }
                return capitalize(thana) + " Police Station, Dhaka";
            }
        }

        // 2.5. Generic GPS labels retain the citizen's registered station when available.
        if (isGenericGpsLocation(cleanLocation) && citizenStation != null && !citizenStation.isEmpty()) {
            String citizenKeyword = lower(extractThanaKeyword(citizenStation));
            for (String station : registeredStations) {
                String stationKeyword = lower(extractThanaKeyword(station));
                if (!citizenKeyword.isEmpty() && !stationKeyword.isEmpty()
                        && (citizenKeyword.contains(stationKeyword)
                        || stationKeyword.contains(citizenKeyword))) {
                    return station;
                }
            }
        }

        // 3. GPS proximity to stations for which a known center is available.
        if (latitude != null && longitude != null
                && latitude != 0.0 && longitude != 0.0
                && (Math.abs(latitude) > 0.01 || Math.abs(longitude) > 0.01)) {
            String closestStation = null;
            double closestDistance = Double.POSITIVE_INFINITY;
            for (String station : registeredStations) {
                Coordinates center = getStationCenterCoordinates(station);
                if (center != null) {
                    double distance = haversineDistanceKm(
                            latitude, longitude, center.latitude(), center.longitude());
                    if (distance < closestDistance) {
                        closestDistance = distance;
                        closestStation = station;
                    }
                }
            }
            if (closestStation != null) {
                return closestStation;
            }
        }

        // 4. Fallback to the citizen's registered home station, if one matches.
        if (citizenStation != null && !citizenStation.isEmpty()) {
            String citizenKeyword = lower(extractThanaKeyword(citizenStation));
            for (String station : registeredStations) {
                String stationKeyword = lower(extractThanaKeyword(station));
                if (citizenKeyword.contains(stationKeyword) || stationKeyword.contains(citizenKeyword)) {
                    return station;
                }
            }
        }
        return registeredStations.get(0);
    }

    public boolean isSameThana(String officerStation, String reportThana) {
        Set<String> officerThanas = thanaNames(officerStation);
        Set<String> reportThanas = thanaNames(reportThana);
        return officerThanas.stream().anyMatch(reportThanas::contains);
    }

    public String getConsumerOfficerDistrict(User officer) {
        if (officer == null) {
            return "";
        }
        String assigned = normalizeConsumerDistrict(orEmpty(officer.getAssignedDistrict()));
        if (!assigned.isEmpty()) {
            return assigned;
        }

        String station = sanitizeLower(orEmpty(officer.getStationOrThana()));
        List<String> districtNames = longestFirst(BangladeshGeoData.districts().keySet());
        for (String district : districtNames) {
            String key = sanitizeLower(district);
            if (containsWholePhrase(station, key)) {
                return normalizeConsumerDistrict(district);
            }
        }

        // Legacy DNCRP accounts may store only a Thana name; use its nearest district center.
        List<String> thanaNames = longestFirst(BangladeshGeoData.thanas().keySet());
        for (String thana : thanaNames) {
            String key = sanitizeLower(thana);
            if (containsWholePhrase(station, key)) {
                Coordinates thanaCenter = BangladeshGeoData.thanas().get(thana);
                String nearestDistrict = null;
                double nearestDistance = Double.POSITIVE_INFINITY;
                for (Map.Entry<String, Coordinates> district : BangladeshGeoData.districts().entrySet()) {
                    double latitudeDelta = district.getValue().latitude() - thanaCenter.latitude();
                    double longitudeDelta = district.getValue().longitude() - thanaCenter.longitude();
                    double distance = latitudeDelta * latitudeDelta + longitudeDelta * longitudeDelta;
                    if (distance < nearestDistance) {
                        nearestDistance = distance;
                        nearestDistrict = district.getKey();
                    }
                }
                return normalizeConsumerDistrict(nearestDistrict);
            }
        }
        return "";
    }

    public boolean isConsumerDistrictMatch(String districtA, String districtB) {
        String normalizedA = normalizeConsumerDistrict(districtA);
        String normalizedB = normalizeConsumerDistrict(districtB);
        return !normalizedA.isEmpty() && !normalizedB.isEmpty() && normalizedA.equals(normalizedB);
    }

    public boolean isConsumerInJurisdiction(
            String officerStation, String shopThana, String shopDistrict) {
        if (officerStation == null || officerStation.isEmpty()) {
            return false;
        }
        String station = lower(officerStation.trim());
        if (containsAny(station, "central", "hq", "commission", "directorate", "national", "intake", "command")) {
            return true;
        }

        ConsumerJurisdiction jurisdiction = parseConsumerJurisdiction(officerStation);
        String thana = lower(orEmpty(shopThana).trim());
        String district = lower(orEmpty(shopDistrict).trim());

        if (!jurisdiction.thanaKeyword().isEmpty()) {
            String officerThana = jurisdiction.thanaKeyword();
            boolean thanaMatches = officerThana.contains(thana)
                    || thana.contains(officerThana)
                    || isSameThana(officerThana, thana);
            if (!thanaMatches) {
                return false;
            }
            if (!jurisdiction.districtKeyword().isEmpty() && !district.isEmpty()) {
                return districtMatches(jurisdiction.districtKeyword(), district);
            }
            return true;
        }
        if (!jurisdiction.districtKeyword().isEmpty()) {
            return districtMatches(jurisdiction.districtKeyword(), district);
        }
        return true;
    }

    public boolean isOfficerInJurisdiction(
            String officerStation, String reportThana, String reportDistrict) {
        if (officerStation == null || officerStation.isEmpty()
                || reportThana == null || reportThana.isEmpty()) {
            return false;
        }
        String station = lower(officerStation);
        String thana = lower(reportThana.trim());
        if (isSameThana(officerStation, reportThana)) {
            return true;
        }
        if (thana.contains(station) || station.contains(thana)) {
            return true;
        }
        if (reportDistrict != null && !reportDistrict.isEmpty()) {
            String district = lower(reportDistrict.trim());
            return station.contains(district)
                    && (station.contains("sadar") || station.contains("kotwali")
                    || station.contains("hq") || station.contains("reserve"));
        }
        return false;
    }

    public List<User> findOfficersForJurisdiction(
            List<User> officers, String thana, String district) {
        if (officers == null) {
            return List.of();
        }
        List<User> policeOfficers = officers.stream()
                .filter(JurisdictionService::isPoliceOfficer)
                .toList();
        List<User> matched = policeOfficers.stream()
                .filter(officer -> isOfficerInJurisdiction(
                        officer.getStationOrThana(), thana, district))
                .toList();
        if (!matched.isEmpty()) {
            return matched;
        }
        if (district != null && !district.isEmpty()) {
            String districtKeyword = lower(district.trim());
            List<User> districtMatches = policeOfficers.stream()
                    .filter(officer -> lower(orEmpty(officer.getStationOrThana()))
                            .contains(districtKeyword))
                    .toList();
            if (!districtMatches.isEmpty()) {
                return districtMatches;
            }
        }
        return List.of();
    }

    public Coordinates getStationCenterCoordinates(String stationOrThana) {
        if (stationOrThana == null || stationOrThana.isEmpty()) {
            return null;
        }
        String keyword = lower(extractThanaKeyword(stationOrThana));
        for (String part : splitStationParts(keyword)) {
            for (Map.Entry<String, Coordinates> entry : KNOWN_STATION_COORDINATES.entrySet()) {
                if (part.contains(entry.getKey()) || entry.getKey().contains(part)) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    public OfficerCredentials formatOfficerCredentials(User officer, String reportDistrict) {
        String rawName = orDefault(officer.getFullName(), "Officer").trim();
        String designation = orDefault(officer.getDesignation(), "Sub-Inspector").trim();
        String lowerName = lower(rawName);
        boolean alreadyTitled = List.of(
                        "si ", "inspector", "asi ", "oc ", "constable", "asp ", "officer-in-charge")
                .stream()
                .anyMatch(lowerName::startsWith);
        String formalTitle = alreadyTitled ? rawName : designation + " " + rawName;

        String district = reportDistrict == null || reportDistrict.isEmpty() ? "DMP" : reportDistrict;
        String districtCode = NON_ASCII_LETTERS.matcher(district).replaceAll("");
        districtCode = districtCode.substring(0, Math.min(3, districtCode.length())).toUpperCase(Locale.ROOT);
        String badge = orEmpty(officer.getBadgeNumber()).trim();
        if (badge.isEmpty() || List.of("DMP-", "CMP-", "BP-", "MYM-").contains(badge)) {
            String digits = orEmpty(officer.getId()).replaceAll("[^0-9]", "");
            String shortNumber = digits.isEmpty()
                    ? Integer.toString(ThreadLocalRandom.current().nextInt(1000, 10000))
                    : digits.substring(Math.max(0, digits.length() - 4));
            badge = "BP-" + districtCode + "-" + shortNumber;
        }
        return new OfficerCredentials(formalTitle, badge);
    }

    public SuitabilityResult calculateOfficerSuitability(
            User officer, CrimeReport report, int activeCases) {
        double score = 100.0;
        List<String> rationale = new ArrayList<>();

        String designation = lower(orEmpty(officer.getDesignation()));
        String department = lower(orEmpty(officer.getDepartment()));
        String fullName = lower(orEmpty(officer.getFullName()));
        String severity = orDefault(report.getSeverity(), "MEDIUM").toUpperCase(Locale.ROOT);
        String crimeType = orDefault(report.getCrimeType(), "OTHER").toUpperCase(Locale.ROOT);

        boolean senior = containsAny(designation, "inspector", "oc", "officer-in-charge",
                "superintendent", "asp", "commissioner")
                || containsAny(fullName, "inspector", "oc", "officer-in-charge",
                "superintendent", "asp", "commissioner");
        boolean subInspector = (containsAny(designation, "sub-inspector", "si", "investigating officer")
                || containsAny(fullName, "sub-inspector", "si", "investigating officer"))
                && !senior;
        boolean assistantSubInspector = containsAny(designation, "assistant sub-inspector", "asi", "constable")
                || containsAny(fullName, "assistant sub-inspector", "asi", "constable");

        if ("CRITICAL".equals(severity) || "HIGH".equals(severity)) {
            if (senior) {
                score += 45;
                rationale.add("Senior Command Rank (" + orDefault(officer.getDesignation(), "Inspector")
                        + ") assigned for High/Critical severity incident");
            } else if (subInspector) {
                score += 25;
                rationale.add("Sub-Inspector authorized as primary Investigating Officer for serious crime");
            } else {
                score -= 15;
            }
        } else if ("MEDIUM".equals(severity)) {
            if (subInspector) {
                score += 40;
                rationale.add("Sub-Inspector matched as primary Investigating Officer for Medium severity offense");
            } else if (senior) {
                score += 25;
                rationale.add("Senior Inspector (" + orDefault(officer.getDesignation(), "Inspector")
                        + ") assigned for case supervision");
            } else if (assistantSubInspector) {
                score += 15;
                rationale.add("Assistant Sub-Inspector assigned to assist inquiry");
            }
        } else {
            if (assistantSubInspector || subInspector) {
                score += 40;
                rationale.add("Field Officer (ASI/SI) matched for Routine/Low severity inquiry");
            } else if (senior) {
                score += 10;
                rationale.add("Supervisory officer assignment");
            }
        }

        List<String> cyberCrimes = List.of("CYBER", "ONLINE", "FRAUD", "SCAM", "FINANCIAL", "HACK",
                "HARASSMENT_ONLINE");
        List<String> womenChildCrimes = List.of("DOMESTIC", "WOMEN", "CHILD", "EVE_TEASING",
                "STALKING", "RAPE", "ABUSE");
        List<String> violentCrimes = List.of("ROBBERY", "ARMED", "MURDER", "HOMICIDE", "ASSAULT",
                "KIDNAPPING", "EXTORTION", "NARCOTICS", "DRUG");
        List<String> generalCrimes = List.of("THEFT", "BURGLARY", "VANDALISM", "NUISANCE", "LOST", "DISPUTE");

        if (containsAny(crimeType, cyberCrimes)) {
            if (containsAny(department, "cyber", "digital", "cid", "it", "fraud", "forensics")) {
                score += 40;
                rationale.add("Specialized in Cyber Crime & Digital Forensics Cell");
            }
        } else if (containsAny(crimeType, womenChildCrimes)) {
            if (containsAny(department, "women", "child", "welfare", "victim", "help desk")) {
                score += 40;
                rationale.add("Specialized in Women & Children Support Desk");
            }
        } else if (containsAny(crimeType, violentCrimes)) {
            if (containsAny(department, "detective", "db", "crime", "violent", "operations")) {
                score += 40;
                rationale.add("Specialized in Detective Branch / Violent Crimes Division");
            }
        } else if (containsAny(crimeType, generalCrimes)
                && containsAny(department, "general", "investigation", "inquiry", "patrol", "crime")) {
            score += 30;
            rationale.add("Specialized in General Thana Inquiries & Property Crimes");
        }

        score -= activeCases * 10.0;
        if (activeCases == 0) {
            rationale.add("Optimal caseload capacity (0 active cases)");
        } else {
            rationale.add("Workload capacity factor (" + activeCases + " active case(s) currently open)");
        }

        String thana = lower(orEmpty(report.getThana()).trim());
        String station = lower(orEmpty(officer.getStationOrThana()));
        if (!thana.isEmpty() && station.contains(thana)) {
            score += 25;
            rationale.add("Direct Thana jurisdiction posting");
        } else {
            score += 10;
            rationale.add("District Police Reserve deployment");
        }
        return new SuitabilityResult(score, rationale);
    }

    public boolean isSosInPoliceJurisdiction(
            String officerStation, SOSRequest sos, List<User> officers) {
        if (sos == null) {
            return false;
        }
        return isSosInPoliceJurisdiction(
                officerStation,
                sos.getLocationName(),
                sos.getLatitude(),
                sos.getLongitude(),
                sos.getAssignedStation(),
                officers);
    }

    public boolean isSosInPoliceJurisdiction(
            String officerStation,
            String locationName,
            Double latitude,
            Double longitude,
            String assignedStation,
            List<User> officers) {
        if (officerStation == null || officerStation.isEmpty()) {
            return false;
        }

        String officer = lower(officerStation);
        if (containsAny(officer, "central command", "headquarters", "hq")) {
            return true;
        }

        String officerKeyword = lower(extractThanaKeyword(officerStation));
        List<String> officerParts = splitStationParts(officerKeyword);
        String location = lower(locationName);
        if (isGenericGpsLocation(location)) {
            return true;
        }

        for (String knownThana : KNOWN_STATION_COORDINATES.keySet()) {
            if (location.contains(knownThana)) {
                return officerParts.stream().anyMatch(part -> part.contains(knownThana))
                        || officer.contains(knownThana);
            }
        }

        if (assignedStation != null && !assignedStation.isEmpty()) {
            List<String> assignedParts = splitStationParts(
                    lower(extractThanaKeyword(assignedStation)));
            for (String officerPart : officerParts) {
                for (String assignedPart : assignedParts) {
                    if (!officerPart.isEmpty() && !assignedPart.isEmpty()
                            && (officerPart.contains(assignedPart) || assignedPart.contains(officerPart))) {
                        return true;
                    }
                }
            }
            if (assignedStation.trim().equalsIgnoreCase(officerStation.trim())) {
                return true;
            }
            return false;
        }

        if (officers != null) {
            String coveringStation = determineSosStation(officers, locationName, latitude, longitude, null);
            List<String> coveringParts = splitStationParts(
                    lower(extractThanaKeyword(coveringStation)));
            for (String officerPart : officerParts) {
                for (String coveringPart : coveringParts) {
                    if (!officerPart.isEmpty() && !coveringPart.isEmpty()
                            && (officerPart.contains(coveringPart) || coveringPart.contains(officerPart))) {
                        return true;
                    }
                }
            }
            return false;
        }

        return officerParts.stream()
                .anyMatch(part -> part.length() >= 3 && location.contains(part));
    }

    public double haversineDistanceKm(
            double latitude1, double longitude1, double latitude2, double longitude2) {
        double radiusKm = 6371.0;
        double deltaLatitude = Math.toRadians(latitude2 - latitude1);
        double deltaLongitude = Math.toRadians(longitude2 - longitude1);
        double a = Math.sin(deltaLatitude / 2) * Math.sin(deltaLatitude / 2)
                + Math.cos(Math.toRadians(latitude1)) * Math.cos(Math.toRadians(latitude2))
                * Math.sin(deltaLongitude / 2) * Math.sin(deltaLongitude / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return radiusKm * c;
    }

    public String normalizeConsumerDistrict(String value) {
        String normalized = sanitizeLower(orEmpty(value));
        normalized = normalized.replaceAll("\\b(district|dist|zilla|zila|division|of)\\b", " ");
        normalized = MULTIPLE_SPACES.matcher(normalized).replaceAll(" ").trim();
        return CONSUMER_DISTRICT_ALIASES.getOrDefault(normalized, normalized);
    }

    public ConsumerJurisdiction parseConsumerJurisdiction(String stationOrThana) {
        if (stationOrThana == null || stationOrThana.isEmpty()) {
            return new ConsumerJurisdiction("", "");
        }
        String raw = stationOrThana.trim();
        String lower = lower(raw);
        if (containsAny(lower, "central", "directorate", "hq", "headquarters", "command",
                "national", "intake", "commission")) {
            return new ConsumerJurisdiction("", "");
        }

        String thanaKeyword = "";
        String districtKeyword = "";
        if (raw.contains(",")) {
            String[] parts = raw.split(",", -1);
            String thanaCandidate = parts[0].trim();
            if (!containsAny(lower(thanaCandidate), "central", "command", "directorate",
                    "hq", "headquarters", "national", "intake")) {
                thanaKeyword = lower(extractThanaKeyword(thanaCandidate).trim());
            }
            if (parts.length > 1) {
                districtKeyword = CONSUMER_DISTRICT_LABELS.matcher(parts[1].trim().toLowerCase(Locale.ROOT))
                        .replaceAll("")
                        .trim();
            }
        } else {
            for (String district : BANGLADESH_DISTRICTS) {
                if (lower.contains(district)) {
                    districtKeyword = district;
                    break;
                }
            }
            if (!containsAny(lower, "central", "directorate", "hq", "command",
                    "headquarters", "national", "intake")) {
                thanaKeyword = lower(extractThanaKeyword(raw).trim());
            }
        }
        return new ConsumerJurisdiction(thanaKeyword, districtKeyword);
    }

    public record OfficerCredentials(String formalTitle, String badgeNumber) {
    }

    public record SuitabilityResult(double score, List<String> rationale) {
        public SuitabilityResult {
            rationale = List.copyOf(rationale);
        }
    }

    public record ConsumerJurisdiction(String thanaKeyword, String districtKeyword) {
    }

    private Set<String> thanaNames(String stationOrThana) {
        if (stationOrThana == null || stationOrThana.isEmpty()) {
            return Set.of();
        }
        String beforeDistrict = stationOrThana.split(",", -1)[0];
        Set<String> names = new LinkedHashSet<>();
        for (String part : beforeDistrict.split("[/|]")) {
            String keyword = lower(extractThanaKeyword(part).trim());
            if (!keyword.isEmpty()) {
                names.add(keyword);
            }
        }
        return names;
    }

    private List<String> registeredStations(List<User> officers) {
        if (officers == null) {
            return List.of();
        }
        Set<String> stations = new LinkedHashSet<>();
        for (User officer : officers) {
            if (isPoliceOfficer(officer)) {
                String station = officer.getStationOrThana();
                if (station != null && !station.trim().isEmpty()) {
                    stations.add(station.trim());
                }
            }
        }
        return List.copyOf(stations);
    }

    private static boolean isPoliceOfficer(User officer) {
        return officer != null && "POLICE".equals(officer.getRole());
    }

    private static List<String> splitStationParts(String value) {
        List<String> parts = new ArrayList<>();
        for (String part : value.split("[/,]")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                parts.add(trimmed);
            }
        }
        return parts;
    }

    private static boolean isGenericGpsLocation(String location) {
        return containsAny(location, "dhaka metropolitan area", "current gps pinpoint", "gps locked");
    }

    private static boolean districtMatches(String first, String second) {
        if (first.isEmpty() || second.isEmpty()) {
            return true;
        }
        if (first.contains(second) || second.contains(first)) {
            return true;
        }
        return (first.equals("chittagong") || first.equals("chattogram"))
                && (second.equals("chittagong") || second.equals("chattogram"));
    }

    private static boolean containsWholePhrase(String value, String phrase) {
        if (phrase.isEmpty()) {
            return false;
        }
        Pattern pattern = Pattern.compile("\\b" + Pattern.quote(phrase) + "\\b");
        return pattern.matcher(value).find();
    }

    private static List<String> longestFirst(Set<String> names) {
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(Comparator.comparingInt(String::length).reversed());
        return sorted;
    }

    private static String sanitizeLower(String value) {
        return NON_DISTRICT_CHARACTERS.matcher(value.toLowerCase(Locale.ROOT))
                .replaceAll(" ")
                .trim();
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isEmpty() ? fallback : value;
    }

    private static boolean containsAny(String value, String... candidates) {
        for (String candidate : candidates) {
            if (value.contains(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String value, List<String> candidates) {
        for (String candidate : candidates) {
            if (value.contains(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static String capitalize(String value) {
        if (value.isEmpty()) {
            return value;
        }
        return value.substring(0, 1).toUpperCase(Locale.ROOT)
                + value.substring(1).toLowerCase(Locale.ROOT);
    }

    private static Map<String, Coordinates> stationCoordinates() {
        Map<String, Coordinates> locations = new LinkedHashMap<>();
        locations.put("uttara", new Coordinates(23.8759, 90.3800));
        locations.put("gulshan", new Coordinates(23.7925, 90.4150));
        locations.put("banani", new Coordinates(23.7937, 90.4043));
        locations.put("dhanmondi", new Coordinates(23.7465, 90.3760));
        locations.put("mirpur", new Coordinates(23.8071, 90.3686));
        locations.put("mohammadpur", new Coordinates(23.7538, 90.3620));
        locations.put("tejgaon", new Coordinates(23.7685, 90.3950));
        locations.put("motijheel", new Coordinates(23.7314, 90.4180));
        locations.put("ramna", new Coordinates(23.7390, 90.4020));
        locations.put("badda", new Coordinates(23.7808, 90.4267));
        locations.put("khilgaon", new Coordinates(23.7500, 90.4250));
        locations.put("paltan", new Coordinates(23.7330, 90.4130));
        locations.put("kotwali", new Coordinates(22.3350, 91.8320));
        locations.put("agrabad", new Coordinates(22.3275, 91.8100));
        locations.put("panchlaish", new Coordinates(22.3590, 91.8215));
        locations.put("sadar", new Coordinates(24.8949, 91.8687));
        return Collections.unmodifiableMap(locations);
    }

    private static Map<String, String> consumerDistrictAliases() {
        Map<String, String> aliases = new LinkedHashMap<>();
        aliases.put("chittagong", "chattogram");
        aliases.put("comilla", "cumilla");
        aliases.put("barisal", "barishal");
        aliases.put("bogra", "bogura");
        aliases.put("jessore", "jashore");
        aliases.put("coxs bazar", "cox s bazar");
        return Collections.unmodifiableMap(aliases);
    }
}
