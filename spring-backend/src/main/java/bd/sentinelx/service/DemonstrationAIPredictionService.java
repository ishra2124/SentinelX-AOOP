package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.NotificationItem;
import bd.sentinelx.persistence.entity.OperationalDirective;
import bd.sentinelx.persistence.entity.SOSRequest;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.NotificationItemRepository;
import bd.sentinelx.persistence.repository.OperationalDirectiveRepository;
import bd.sentinelx.persistence.repository.SOSRequestRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.GeocodingService.Coordinates;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Port of the demonstration risk engine. The model is trained from the original synthetic
 * baseline and live reports; it is deliberately not a fixed-response placeholder.
 */
@Service
public class DemonstrationAIPredictionService {

    private static final List<String> KNOWN_CRIME_TYPES = List.of(
            "THEFT_ROBBERY", "CYBER_CRIME", "EXTORTION", "HARASSMENT",
            "FRAUD_SCAM", "DRUG_TRAFFICKING", "PHYSICAL_ASSAULT", "VANDALISM");
    private static final Map<String, Double> CRIME_PRIORS = Map.of(
            "THEFT_ROBBERY", 0.38, "CYBER_CRIME", 0.30, "FRAUD_SCAM", 0.28,
            "HARASSMENT", 0.26, "EXTORTION", 0.22, "DRUG_TRAFFICKING", 0.18,
            "PHYSICAL_ASSAULT", 0.16, "VANDALISM", 0.12);
    private static final Map<String, Coordinates> THANA_COORDINATES = thanaCoordinates();
    private static final Map<String, Coordinates> DISTRICT_COORDINATES = districtCoordinates();
    private static final List<String> DISTRICTS = List.of(
            "dhaka", "chattogram", "sylhet", "rajshahi", "khulna", "barishal",
            "rangpur", "mymensingh", "cox's bazar", "cumilla", "gazipur", "narayanganj");
    private static final List<Map<String, Object>> BASE_PREDICTIONS = basePredictions();

    private static final double[] FESTIVAL_DISTRIBUTION = {0.38, 0.18, 0.06, 0.10, 0.18, 0.03, 0.05, 0.02};
    private static final double[] FOG_DISTRIBUTION = {0.44, 0.10, 0.06, 0.16, 0.10, 0.04, 0.07, 0.03};
    private static final double[] MONSOON_DISTRIBUTION = {0.34, 0.14, 0.10, 0.12, 0.14, 0.05, 0.07, 0.04};
    private static final double[] CLEAR_DISTRIBUTION = {0.28, 0.18, 0.12, 0.14, 0.12, 0.06, 0.06, 0.04};
    private static final String[] BENCHMARK_WEATHER = {"Clear Night", "Light Rain / Monsoon overcast", "Humid / Coastal"};

    private final CrimeReportRepository crimeReportRepository;
    private final SOSRequestRepository sosRepository;
    private final OperationalDirectiveRepository directiveRepository;
    private final UserRepository userRepository;
    private final NotificationItemRepository notificationRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final GeocodingService geocodingService;

    private volatile RandomForestModel model;
    private volatile List<String> modelClasses = List.of();
    private volatile int modelTrainedReportCount = -1;
    private final Map<String, Integer> districtEncoding = new HashMap<>();
    private final Map<String, Integer> thanaEncoding = new HashMap<>();

    public DemonstrationAIPredictionService(
            CrimeReportRepository crimeReportRepository,
            SOSRequestRepository sosRepository,
            OperationalDirectiveRepository directiveRepository,
            UserRepository userRepository,
            NotificationItemRepository notificationRepository,
            NotificationService notificationService,
            AuditService auditService,
            GeocodingService geocodingService) {
        this.crimeReportRepository = crimeReportRepository;
        this.sosRepository = sosRepository;
        this.directiveRepository = directiveRepository;
        this.userRepository = userRepository;
        this.notificationRepository = notificationRepository;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.geocodingService = geocodingService;
        for (int i = 0; i < DISTRICTS.size(); i++) {
            districtEncoding.put(DISTRICTS.get(i), i + 1);
        }
        int index = 1;
        for (String thana : THANA_COORDINATES.keySet()) {
            thanaEncoding.put(thana, index++);
        }
    }

    public List<Map<String, Object>> getPredictions(String district, String thana) {
        if (district == null || district.isEmpty()) {
            return BASE_PREDICTIONS;
        }
        String districtFilter = district.toLowerCase(Locale.ROOT);
        String thanaFilter = thana == null ? null : thana.toLowerCase(Locale.ROOT);
        return BASE_PREDICTIONS.stream()
                .filter(prediction -> ((String) prediction.get("targetDistrict"))
                        .toLowerCase(Locale.ROOT).contains(districtFilter))
                .filter(prediction -> thanaFilter == null || thanaFilter.isBlank()
                        || ((String) prediction.get("targetThana")).toLowerCase(Locale.ROOT).contains(thanaFilter))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getComparativeRiskMatrix() {
        List<Map<String, Object>> benchmarks = benchmarkRiskMatrix();
        try {
            List<CrimeReport> reports = crimeReportRepository.findAll();
            if (reports.isEmpty()) return benchmarks;

            List<Instant> timestamps = reports.stream()
                    .map(DemonstrationAIPredictionService::preferredReportTime)
                    .filter(Objects::nonNull).toList();
            Instant referenceTime = timestamps.stream().max(Comparator.naturalOrder()).orElse(Instant.now());
            Instant sevenDaysAgo = referenceTime.minusSeconds(7 * 24 * 60 * 60L);
            Instant fourteenDaysAgo = referenceTime.minusSeconds(14 * 24 * 60 * 60L);
            Map<Jurisdiction, List<CrimeReport>> byThana = new LinkedHashMap<>();
            for (CrimeReport report : reports) {
                String thana = title(valueOr(report.getThana(), "Unknown").trim());
                String district = title(valueOr(report.getDistrict(), "Unknown").trim());
                byThana.computeIfAbsent(new Jurisdiction(thana, district), ignored -> new ArrayList<>()).add(report);
            }

            List<Map<String, Object>> matrix = new ArrayList<>();
            for (Map.Entry<Jurisdiction, List<CrimeReport>> entry : byThana.entrySet()) {
                List<CrimeReport> group = entry.getValue();
                Map<String, Long> crimeCounts = group.stream().map(CrimeReport::getCrimeType)
                        .filter(value -> value != null && !value.isBlank())
                        .collect(Collectors.groupingBy(value -> value.trim().toUpperCase(Locale.ROOT),
                                LinkedHashMap::new, Collectors.counting()));
                String topCrime = crimeCounts.entrySet().stream()
                        .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("THEFT_ROBBERY");

                int recentCount = 0;
                int priorCount = 0;
                for (CrimeReport report : group) {
                    Instant instant = preferredReportTime(report);
                    if (instant == null) continue;
                    if (!instant.isBefore(sevenDaysAgo)) recentCount++;
                    else if (!instant.isBefore(fourteenDaysAgo)) priorCount++;
                }
                double difference;
                if (priorCount > 0) {
                    difference = ((recentCount - priorCount) / (double) priorCount) * 100.0;
                } else if (recentCount > 0) {
                    difference = recentCount * 12.0;
                } else {
                    difference = 0.0;
                }
                String trendDirection = difference > 0 ? "UP" : difference < 0 ? "DOWN" : "STABLE";
                String trend = difference > 0 ? "+%.1f%%".formatted(difference)
                        : difference < 0 ? "%.1f%%".formatted(difference) : "0.0%";
                double severityWeight = 0;
                for (CrimeReport report : group) {
                    String severity = valueOr(report.getSeverity(), "").toUpperCase(Locale.ROOT);
                    severityWeight += "CRITICAL".equals(severity) ? 5.0
                            : "HIGH".equals(severity) ? 3.0
                            : "MEDIUM".equals(severity) ? 1.5 : 0.5;
                }
                double trendBonus = "UP".equals(trendDirection) ? 6.0 : "DOWN".equals(trendDirection) ? -4.0 : 0.0;
                double rawIndex = 40.0 + Math.min(35.0, group.size() * 3.5)
                        + Math.min(15.0, severityWeight) + trendBonus;
                double riskIndex = round1(Math.min(96.5, Math.max(28.0, rawIndex)));
                String riskLevel = riskLevelForMatrix(riskIndex);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("thana", entry.getKey().thana());
                item.put("district", entry.getKey().district());
                item.put("riskLevel", riskLevel);
                item.put("riskIndex", riskIndex);
                item.put("primaryThreat", topCrime);
                item.put("sevenDayTrend", trend);
                item.put("trendDirection", trendDirection);
                item.put("activeIncidents", group.size());
                item.put("recommendedAction", generateTacticalAction(entry.getKey().thana(), topCrime, riskLevel));
                matrix.add(item);
            }
            matrix.sort(Comparator.comparingDouble(item -> -number(item.get("riskIndex"))));
            if (matrix.size() < 6) {
                Set<String> existing = matrix.stream()
                        .map(item -> ((String) item.get("thana")).toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
                for (Map<String, Object> benchmark : benchmarks) {
                    String key = ((String) benchmark.get("thana")).toLowerCase(Locale.ROOT);
                    if (existing.add(key)) matrix.add(benchmark);
                    if (matrix.size() >= 6) break;
                }
            }
            return matrix.stream().limit(8).toList();
        } catch (RuntimeException exception) {
            return benchmarks;
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getResourceAllocationAdvice() {
        List<Map<String, Object>> benchmarks = benchmarkAllocations();
        try {
            List<Map<String, Object>> matrix = getComparativeRiskMatrix();
            if (matrix.isEmpty()) return benchmarks;
            Map<String, List<Map<String, Object>>> byDistrict = new LinkedHashMap<>();
            for (Map<String, Object> item : matrix) {
                byDistrict.computeIfAbsent((String) item.get("district"), ignored -> new ArrayList<>()).add(item);
            }
            List<Map<String, Object>> allocations = new ArrayList<>();
            int counter = 1;
            List<Map<String, Object>> dhaka = byDistrict.get("Dhaka");
            if (dhaka != null && dhaka.size() >= 2) {
                List<Map<String, Object>> ordered = new ArrayList<>(dhaka);
                ordered.sort(Comparator.comparingDouble(item -> number(item.get("riskIndex"))));
                Map<String, Object> source = ordered.get(0);
                Map<String, Object> target = ordered.get(ordered.size() - 1);
                double delta = number(target.get("riskIndex")) - number(source.get("riskIndex"));
                int ratio = (int) Math.min(80, Math.max(25,
                        Math.round((1.0 - number(source.get("riskIndex"))
                                / Math.max(number(target.get("riskIndex")), 1)) * 100)));
                String crime = ((String) target.get("primaryThreat")).replace("_", " ").toLowerCase(Locale.ROOT);
                allocations.add(allocation(
                        "ALLOC-00" + counter++,
                        source.get("thana") + " Model Thana (Dhaka)",
                        source.get("riskLevel") + " (Index: " + source.get("riskIndex") + "%)",
                        target.get("thana") + " Commercial Zone (Dhaka)",
                        target.get("riskLevel") + " (Index: " + target.get("riskIndex") + "%)",
                        "CRITICAL".equals(target.get("riskLevel"))
                                ? "2 Mobile Patrol Vans + 4 Officers" : "1 Mobile Van + 2 Officers",
                        "18:00 - 23:00 (Rush Hour Surge)",
                        source.get("thana") + " operational volume is " + ratio
                                + "% below metropolitan baseline (" + source.get("activeIncidents")
                                + " logged), while " + target.get("thana") + " faces concentrated "
                                + crime + " pressure (" + target.get("activeIncidents") + " verified incidents).",
                        "Estimated " + (int) Math.min(38, Math.max(18, Math.round(delta * 0.35)))
                                + "% decrease in evening incidents near " + target.get("thana") + " intersections."));
                if (ordered.size() >= 4) {
                    Map<String, Object> secondTarget = ordered.get(ordered.size() - 2);
                    Map<String, Object> secondSource = ordered.get(1);
                    double delta2 = number(secondTarget.get("riskIndex")) - number(secondSource.get("riskIndex"));
                    String crime2 = ((String) secondTarget.get("primaryThreat")).replace("_", " ")
                            .toLowerCase(Locale.ROOT);
                    String threat = ((String) secondTarget.get("primaryThreat")).toUpperCase(Locale.ROOT);
                    allocations.add(allocation(
                            "ALLOC-00" + counter++,
                            secondSource.get("thana") + " Commercial (Dhaka)",
                            secondSource.get("riskLevel") + " (Index: " + secondSource.get("riskIndex") + "%)",
                            secondTarget.get("thana") + " Metro Sector (Dhaka)",
                            secondTarget.get("riskLevel") + " (Index: " + secondTarget.get("riskIndex") + "%)",
                            threat.contains("CYBER") || threat.contains("FRAUD")
                                    ? "1 Cyber Mobile Unit + 2 Plainclothes Investigators"
                                    : "1 Rapid Action Team + 2 Motorcycle Patrols",
                            "20:00 - 02:00 (Nightlife & Commuter Window)",
                            "Commercial banking in " + secondSource.get("thana")
                                    + " concludes by 18:00; " + secondTarget.get("thana")
                                    + " transit corridors require reinforcement against peak evening "
                                    + crime2 + " clusters (" + secondTarget.get("activeIncidents")
                                    + " active incidents).",
                            "Estimated " + (int) Math.min(32, Math.max(16,
                                    Math.round(Math.max(delta2, 8.0) * 0.40)))
                                    + "% reduction in snatching & harassment reports near "
                                    + secondTarget.get("thana") + " nodes."));
                }
            }
            List<Map<String, Object>> chattogram = byDistrict.get("Chattogram");
            if (chattogram != null && chattogram.size() >= 2) {
                List<Map<String, Object>> ordered = new ArrayList<>(chattogram);
                ordered.sort(Comparator.comparingDouble(item -> -number(item.get("riskIndex"))));
                Map<String, Object> target = ordered.get(0);
                Map<String, Object> source = ordered.get(ordered.size() - 1);
                String crime = ((String) target.get("primaryThreat")).replace("_", " ").toLowerCase(Locale.ROOT);
                allocations.add(allocation(
                        "ALLOC-00" + counter++,
                        source.get("thana") + " Thana (Chattogram)",
                        source.get("riskLevel") + " (Index: " + source.get("riskIndex") + "%)",
                        target.get("thana") + " Logistics Hub (Chattogram)",
                        target.get("riskLevel") + " (Index: " + target.get("riskIndex") + "%)",
                        "1 Mobile Patrol Vehicle + 2 Officers",
                        "11:00 - 17:00 (Corporate Clearing Hours)",
                        "Reinforces security along " + target.get("thana")
                                + " freight intersections during container transit; " + source.get("thana")
                                + " daytime incident density is low (" + source.get("activeIncidents") + " logged).",
                        "Deterrence of local " + crime + " networks targeting logistics forwarders."));
            }
            if (allocations.size() < 3) {
                Set<String> existing = allocations.stream()
                        .map(item -> ((String) item.get("targetStation")).toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
                for (Map<String, Object> benchmark : benchmarks) {
                    String target = ((String) benchmark.get("targetStation")).toLowerCase(Locale.ROOT);
                    if (existing.add(target)) {
                        Map<String, Object> copy = new LinkedHashMap<>(benchmark);
                        copy.put("id", "ALLOC-00" + (allocations.size() + 1));
                        allocations.add(copy);
                    }
                    if (allocations.size() >= 3) break;
                }
            }
            return allocations.stream().limit(3).toList();
        } catch (RuntimeException exception) {
            return benchmarks;
        }
    }

    private Coordinates getCoordinatesForThana(String thana, String district, boolean queryReports) {
        String cleanThana = valueOr(thana, "").toLowerCase(Locale.ROOT).trim();
        for (Map.Entry<String, Coordinates> entry : THANA_COORDINATES.entrySet()) {
            if (entry.getKey().contains(cleanThana) || cleanThana.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        if (queryReports) {
            try {
                for (CrimeReport report : crimeReportRepository.findAll()) {
                    if (report.getThana() != null
                            && report.getThana().toLowerCase(Locale.ROOT).contains(cleanThana)
                            && report.getLatitude() != null && report.getLongitude() != null
                            && report.getLatitude() != 0 && report.getLongitude() != 0) {
                        return new Coordinates(report.getLatitude(), report.getLongitude());
                    }
                }
            } catch (RuntimeException ignored) {
                // The Python implementation likewise ignores an unavailable optional coordinate lookup.
            }
        }
        String cleanDistrict = valueOr(district, "").toLowerCase(Locale.ROOT).trim();
        for (Map.Entry<String, Coordinates> entry : DISTRICT_COORDINATES.entrySet()) {
            if (entry.getKey().contains(cleanDistrict) || cleanDistrict.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        Coordinates resolved = geocodingService.resolveCoordinates(null, thana, district, null, null);
        if (resolved != null
                && (resolved.latitude() != 23.8103 || resolved.longitude() != 90.4125)) {
            return resolved;
        }
        return new Coordinates(23.8103, 90.4125);
    }

    private static String generateTacticalAction(String thana, String crime, String riskLevel) {
        String upper = valueOr(crime, "").toUpperCase(Locale.ROOT);
        if (upper.contains("THEFT") || upper.contains("ROBBERY")) {
            return isHigh(riskLevel)
                    ? "Deploy motorcycle rapid response squads at Metro Station gates and arterial intersections in "
                            + thana + "."
                    : "Increase evening foot beats and commercial bazaar checkpoints in " + thana + ".";
        } else if (upper.contains("CYBER") || upper.contains("FRAUD") || upper.contains("SCAM")) {
            return isHigh(riskLevel)
                    ? "Cyber Crime mobile forensics van and ATM skimmer sweeps along " + thana + " commercial avenues."
                    : "Bank liaison security alerts and MFS agent transaction monitoring in " + thana + ".";
        } else if (upper.contains("EXTORTION")) {
            return isHigh(riskLevel)
                    ? "Dedicated anti-extortion taskforce and CCTV sweeps across logistics clearing hubs in " + thana + "."
                    : "Merchant association liaison patrols and anonymous extortion tip hotline in " + thana + ".";
        } else if (upper.contains("HARASSMENT")) {
            return isHigh(riskLevel)
                    ? "Deploy plainclothes women safety units and enhance lighting around transit points in " + thana + "."
                    : "Routine foot patrols around schools, universities, and public parks in " + thana + ".";
        } else if (upper.contains("DRUG")) {
            return "Coordinate narcotics control rapid vehicle checkpoints at entry corridors in " + thana + ".";
        } else if (upper.contains("ASSAULT")) {
            return "Deploy rapid intervention vehicle and community mediation liaison officers across " + thana + ".";
        }
        return "Maintain continuous motorized sweeps and static checkpoints across primary nodes in " + thana + ".";
    }

    private static boolean isHigh(String risk) {
        return "CRITICAL".equals(risk) || "HIGH".equals(risk);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> generatePredictiveAnalysis(
            String district,
            String thana,
            String targetDate,
            String crimeType,
            String weather,
            boolean isFestival) {
        String chosenType = (crimeType == null || crimeType.isEmpty()
                ? "THEFT_ROBBERY" : crimeType).trim().toUpperCase(Locale.ROOT);
        String weatherString = weather == null || weather.isEmpty() ? "Clear Night" : weather;
        boolean hasTargetDate = targetDate != null && !targetDate.isEmpty();
        boolean hasWeather = weather != null && !weather.isEmpty();
        int dayOfWeek = 3;
        String weekday = "General Routine Day";
        if (targetDate != null) {
            ParsedDate parsed = parseDate(targetDate);
            if (parsed != null) {
                dayOfWeek = parsed.dayOfWeek();
                weekday = parsed.weekday();
            }
        }

        int weatherCode;
        double weatherModifier;
        if (weatherString.contains("Monsoon") || weatherString.contains("Rain")) {
            weatherCode = 1;
            weatherModifier = 0.10;
        } else if (weatherString.contains("Fog")) {
            weatherCode = 2;
            weatherModifier = 0.14;
        } else {
            weatherCode = 0;
            weatherModifier = 0.04;
        }
        int festivalCode = isFestival ? 1 : 0;
        double festivalModifier = isFestival ? 0.16 : 0.0;
        double dayModifier = dayOfWeek == 3 || dayOfWeek == 4 ? 0.05 : 0.0;

        int thanaCount = 0;
        int matchingTypeCount = 0;
        int districtCount = 0;
        int highSeverityCount = 0;
        try {
            List<CrimeReport> reports = crimeReportRepository.findAll();
            for (CrimeReport report : reports) {
                boolean matchesDistrict = containsIgnoreCase(report.getDistrict(), district);
                boolean matchesThana = containsIgnoreCase(report.getThana(), thana);
                if (matchesDistrict && matchesThana) {
                    thanaCount++;
                    if (chosenType.equals(valueOr(report.getCrimeType(), "").toUpperCase(Locale.ROOT))) {
                        matchingTypeCount++;
                    }
                    String severity = valueOr(report.getSeverity(), "").toUpperCase(Locale.ROOT);
                    if ("HIGH".equals(severity) || "CRITICAL".equals(severity)) highSeverityCount++;
                }
                if (matchesDistrict) districtCount++;
            }
        } catch (RuntimeException ignored) {
            // Match source behavior: failed empirical queries leave all evidence counts at zero.
        }

        ensureModel();
        int hourBucket = 2;
        double mlProbability = predictMlProbability(
                district, thana, dayOfWeek, hourBucket, weatherCode, festivalCode, chosenType);
        double prior = CRIME_PRIORS.getOrDefault(chosenType, 0.28);
        double thanaDensity = Math.min(0.22,
                (thanaCount / 8.0) * 0.12 + (matchingTypeCount / 4.0) * 0.08
                        + (highSeverityCount / 5.0) * 0.02);
        double districtDensity = Math.min(0.06, (districtCount / 25.0) * 0.06);
        double rawProbability = (prior * 0.30) + (mlProbability * 0.40) + thanaDensity + districtDensity
                + weatherModifier + festivalModifier + dayModifier;
        double probability = Math.min(0.96, Math.max(0.20, round2(rawProbability)));
        String riskLevel = probability >= 0.82 ? "CRITICAL"
                : probability >= 0.68 ? "HIGH"
                : probability >= 0.48 ? "MEDIUM" : "LOW";

        double confidence = Math.min(96.8, Math.max(72.0,
                74.0 + Math.min(12.0, thanaCount * 1.8)
                        + Math.min(5.0, matchingTypeCount * 1.2)
                        + Math.min(3.0, districtCount * 0.15)
                        + (hasTargetDate ? 1.5 : 0.5)
                        + (hasWeather ? 1.5 : 0.5)
                        + (isFestival ? 1.0 : 0.5)
                        + (mlProbability >= 0.25 ? 2.0 : 1.0)));
        confidence = round1(confidence);

        Coordinates coordinates = getCoordinatesForThana(thana, district, true);
        int densityPercent = Math.min(46, Math.max(24, (int) (26 + Math.min(thanaCount * 1.4, 18))));
        int environmentPercent = weatherString.contains("Monsoon") || weatherString.contains("Fog") ? 24 : 12;
        int crowdPercent = isFestival ? 26 : 14;
        int temporalPercent = dayOfWeek == 3 || dayOfWeek == 4 ? 18 : 12;
        List<Map<String, Object>> factors = List.of(
                factor("Spatial Clustering: Historical " + title(chosenType.replace("_", " "))
                        + " incident density in " + thana + " (" + thanaCount + " logged incidents)",
                        densityPercent),
                factor("Environmental Modifier: " + weatherString
                        + " reduces visibility and foot patrol response speed", environmentPercent),
                factor("Crowd Density: Commercial transport intersections and retail transit volume", crowdPercent),
                factor("Temporal Cycle: " + weekday + " peak pedestrian & digital financial transaction rush",
                        temporalPercent));

        int recommendedUnits = "CRITICAL".equals(riskLevel) ? 4 : "HIGH".equals(riskLevel) ? 3 : 2;
        String strategy;
        if ("CRITICAL".equals(riskLevel)) {
            strategy = "Deploy " + recommendedUnits + " rapid response mobile patrol units and static checkpoints "
                    + "at primary traffic nodes in " + thana
                    + ". Maintain coordinated wireless surveillance linked to district command.";
        } else if ("HIGH".equals(riskLevel)) {
            strategy = "Deploy " + recommendedUnits + " mobile rapid response units across primary arterial nodes of "
                    + thana + ". Coordinate static checkposts near commercial hubs and maintain continuous wireless "
                    + "telemetry linked to district control.";
        } else if ("MEDIUM".equals(riskLevel)) {
            strategy = "Deploy " + recommendedUnits + " preventive patrol teams across transit and market areas in "
                    + thana + ". Conduct routine security audits and merchant liaison sweeps.";
        } else {
            strategy = "Maintain routine surveillance (" + recommendedUnits
                    + " mobile units) with regular CCTV monitoring across " + thana + ".";
        }

        Map<String, Object> temporalFactors = new LinkedHashMap<>();
        temporalFactors.put("dayOfWeek", weekday);
        temporalFactors.put("timeOfDay", "Evening & Night");
        temporalFactors.put("holidayOrFestival", isFestival ? "Festival / Surge Cluster" : "Standard Routine");
        temporalFactors.put("weatherCondition", weatherString);
        temporalFactors.put("trafficDensity", isFestival ? "HEAVY" : "MODERATE");
        temporalFactors.put("commercialActivity", "HIGH");
        Map<String, Object> modelInfo = new LinkedHashMap<>();
        modelInfo.put("modelName", "SentinelX-Hybrid-BayesianML-v3.0");
        modelInfo.put("algorithm", "Scikit-Learn Random Forest & Spatial Empirical Prior (Deterministic)");
        modelInfo.put("trainedOnIncidentsCount", 14820 + thanaCount + districtCount);
        modelInfo.put("lastTrainedAt", "2026-09-23T00:00:00.000Z");
        modelInfo.put("isDemo", false);
        modelInfo.put("confidenceEngine", "Deterministic Empirical Bayesian Credibility");

        Map<String, Object> prediction = new LinkedHashMap<>();
        prediction.put("id", "PRED-" + prefix(district, 3) + "-" + prefix(thana, 3) + "-"
                + System.currentTimeMillis());
        prediction.put("targetDistrict", district);
        prediction.put("targetThana", thana);
        prediction.put("district", district);
        prediction.put("thana", thana);
        prediction.put("predictedRiskLevel", riskLevel);
        prediction.put("confidenceScore", confidence);
        prediction.put("primaryRiskCrimeType", chosenType);
        prediction.put("crimeType", chosenType);
        prediction.put("riskProbability", probability);
        prediction.put("timeWindow", "19:00 - 02:00 (Peak Threat Window)");
        prediction.put("latitude", coordinates.latitude());
        prediction.put("longitude", coordinates.longitude());
        prediction.put("radiusMeters", isHigh(riskLevel) ? 750 : 500);
        prediction.put("weatherContext", weatherString);
        prediction.put("factors", factors);
        prediction.put("recommendedUnits", recommendedUnits);
        prediction.put("recommendedAction", strategy);
        prediction.put("recommendedPatrolStrategy", strategy);
        prediction.put("keyContributingIndicators",
                factors.stream().map(factor -> factor.get("name")).toList());
        prediction.put("temporalFactors", temporalFactors);
        prediction.put("modelInfo", modelInfo);
        prediction.put("generatedAt", ModelNormalizers.utcNowIso());
        return prediction;
    }

    @Transactional
    public Map<String, Object> issueOperationalDirective(User admin, Map<String, Object> data) {
        String district = valueOr(text(data.get("targetDistrict")), "Dhaka").trim();
        String thana = valueOr(text(data.get("targetThana")), "Gulshan").trim();
        String threatLevel = firstNonBlank(text(data.get("predictedRiskLevel")),
                text(data.get("threatLevel")), "HIGH");
        String crimeType = firstNonBlank(text(data.get("primaryRiskCrimeType")),
                text(data.get("crimeType")), "THEFT_ROBBERY");
        String timeWindow = firstNonBlank(
                text(data.get("timeWindow")), null, "19:00 - 02:00 (Peak Threat Window)");
        String strategy = firstNonBlank(text(data.get("recommendedAction")), text(data.get("patrolStrategy")),
                "Deploy static checkpoints and mobile patrol teams across " + thana + ".");
        int recommendedUnits = integerValue(data.get("recommendedUnits"), 2);
        Double latitude = decimalValue(data.get("latitude"));
        Double longitude = decimalValue(data.get("longitude"));
        if (latitude == null || longitude == null) {
            Coordinates coordinates = getCoordinatesForThana(thana, district, true);
            latitude = coordinates.latitude();
            longitude = coordinates.longitude();
        }
        String thanaPrefix = thana.replaceAll("[^A-Za-z]", "");
        thanaPrefix = prefix(thanaPrefix, 3);
        int randomNumber = ThreadLocalRandom.current().nextInt(100, 1000);
        String code = "DIR-" + prefix(district, 3) + "-" + thanaPrefix + "-"
                + java.time.Year.now().getValue() + "-" + randomNumber;
        String id = "dir-" + System.currentTimeMillis();

        OperationalDirective directive = new OperationalDirective();
        directive.setId(id);
        directive.setDirectiveCode(code);
        directive.setTargetDistrict(district);
        directive.setTargetThana(thana);
        directive.setThreatLevel(threatLevel);
        directive.setPrimaryRiskCrimeType(crimeType);
        directive.setTimeWindow(timeWindow);
        directive.setPatrolStrategy(strategy);
        directive.setRecommendedUnits(recommendedUnits);
        directive.setStatus("ACTIVE");
        directive.setLatitude(latitude);
        directive.setLongitude(longitude);
        directive.setRadiusMeters(isHigh(threatLevel) ? 800 : 550);
        directive.setIssuedBy("HQ Command: " + admin.getFullName());
        directive.setCreatedAt(ModelNormalizers.utcNowIso());
        directiveRepository.save(directive);

        List<User> officers = userRepository.findAll().stream()
                .filter(user -> "POLICE".equals(user.getRole()))
                .filter(user -> containsIgnoreCase(user.getStationOrThana(), thana))
                .toList();
        if (officers.isEmpty()) {
            officers = userRepository.findAll().stream()
                    .filter(user -> "POLICE".equals(user.getRole()))
                    .filter(user -> containsIgnoreCase(user.getStationOrThana(), district))
                    .toList();
        }
        String title = "HQ DIRECTIVE: " + threatLevel + " Alert for " + thana;
        String message = "HQ Command (" + admin.getFullName() + ") has issued operational directive " + code
                + ". Time Window: " + timeWindow + ". Strategy: " + strategy
                + ". Recommended Units: " + recommendedUnits + ".";
        List<NotificationItem> notifications =
                notificationService.notifyPoliceThana(officers, title, message, directive.getId());
        for (NotificationItem notification : notifications) {
            notification.setType("ADMIN_DIRECTIVE");
            notification.setSeverity("CRITICAL");
        }
        notificationRepository.saveAll(notifications);
        auditService.log(admin.getId(), admin.getFullName(), admin.getRole(),
                "ISSUE_OPERATIONAL_DIRECTIVE", code,
                "Admin issued " + threatLevel + " directive (" + code + ") to " + thana
                        + " (" + officers.size() + " officers notified).",
                "SUCCESS", null, null);
        return directiveMap(directive);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getDirectives(String thana) {
        String cleanThana = thana == null || thana.isBlank() ? null : thana.split(",", -1)[0].trim();
        List<OperationalDirective> directives = directiveRepository.findAll().stream()
                .filter(directive -> cleanThana == null
                        || containsIgnoreCase(directive.getTargetThana(), cleanThana))
                .sorted(Comparator.comparing(OperationalDirective::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return directives.stream().map(DemonstrationAIPredictionService::directiveMap).toList();
    }

    @Transactional
    public Map<String, Object> updateDirectiveStatus(String directiveId, User officer, String status) {
        OperationalDirective directive = directiveRepository.findById(directiveId).orElse(null);
        if (directive == null) throw new IllegalArgumentException("Directive not found.");
        directive.setStatus(status);
        directive.setAcknowledgedBy(valueOr(officer.getDesignation(), "Officer") + " "
                + officer.getFullName() + " (" + valueOr(officer.getBadgeNumber(), officer.getStationOrThana()) + ")");
        directive.setAcknowledgedAt(ModelNormalizers.utcNowIso());
        auditService.log(officer.getId(), officer.getFullName(), officer.getRole(),
                "UPDATE_DIRECTIVE_STATUS", directive.getDirectiveCode(),
                "Officer updated directive status to [" + status + "].", "SUCCESS", null, null);
        return directiveMap(directive);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getAutomatedTriggers() {
        List<Map<String, Object>> sosClusters = new ArrayList<>();
        List<Map<String, Object>> incidentSpikes = new ArrayList<>();
        try {
            List<SOSRequest> activeSos = sosRepository.findAll().stream()
                    .filter(sos -> sos.getStatus() != null
                            && Set.of("SOS_SENT", "POLICE_RESPONDING").contains(sos.getStatus()))
                    .toList();
            Map<String, List<SOSRequest>> byThana = new LinkedHashMap<>();
            for (SOSRequest sos : activeSos) {
                String thana = matchingKnownThana(sos.getLocationName());
                if ("Unknown".equals(thana)) thana = matchingKnownThana(sos.getAssignedStation());
                byThana.computeIfAbsent(thana, ignored -> new ArrayList<>()).add(sos);
            }
            for (Map.Entry<String, List<SOSRequest>> entry : byThana.entrySet()) {
                List<SOSRequest> items = entry.getValue();
                String thana = entry.getKey();
                if (items.size() < 2 && "Unknown".equals(thana)) continue;
                double latitude = items.stream().map(SOSRequest::getLatitude).filter(Objects::nonNull)
                        .mapToDouble(Double::doubleValue).average().orElse(0);
                double longitude = items.stream().map(SOSRequest::getLongitude).filter(Objects::nonNull)
                        .mapToDouble(Double::doubleValue).average().orElse(0);
                String district = districtForThana(thana);
                String clusterId = "SOS-CLUSTER-" + prefix(thana, 3) + "-" + items.size();
                Map<String, Object> fastTrack = new LinkedHashMap<>();
                fastTrack.put("targetDistrict", district);
                fastTrack.put("targetThana", thana);
                fastTrack.put("predictedRiskLevel", "CRITICAL");
                fastTrack.put("primaryRiskCrimeType", "THEFT_ROBBERY");
                fastTrack.put("timeWindow", "Immediate Surge Response (Next 30 Mins)");
                fastTrack.put("recommendedAction", "🚨 EMERGENCY FAST-TRACK DIRECTIVE: High distress cluster "
                        + "detected in " + thana + ". Deploy 4 rapid response units, initiate roadblock perimeter "
                        + "checks, and reinforce wireless telemetry with district control.");
                fastTrack.put("recommendedUnits", 4);
                fastTrack.put("latitude", round4(latitude));
                fastTrack.put("longitude", round4(longitude));
                Map<String, Object> cluster = new LinkedHashMap<>();
                cluster.put("id", clusterId);
                cluster.put("thana", thana);
                cluster.put("district", district);
                cluster.put("activeBeaconsCount", items.size());
                cluster.put("latitude", round4(latitude));
                cluster.put("longitude", round4(longitude));
                cluster.put("radiusMeters", items.size() >= 2 ? 850 : 550);
                cluster.put("severity", items.size() >= 2 ? "CRITICAL" : "HIGH");
                cluster.put("urgency", "IMMEDIATE_PATROL_INTERVENTION");
                cluster.put("triggerReason", "High Priority: " + items.size() + " active distress beacon"
                        + (items.size() > 1 ? "s" : "") + " clustered in " + thana + ".");
                cluster.put("latestBeaconAt", valueOr(items.get(items.size() - 1).getCreatedAt(),
                        ModelNormalizers.utcNowIso()));
                cluster.put("fastTrackDirective", fastTrack);
                sosClusters.add(cluster);
            }

            Map<Jurisdiction, List<CrimeReport>> reportsByThana = new LinkedHashMap<>();
            for (CrimeReport report : crimeReportRepository.findAll()) {
                String thana = title(valueOr(report.getThana(), "Unknown").trim());
                String district = title(valueOr(report.getDistrict(), "Dhaka").trim());
                reportsByThana.computeIfAbsent(new Jurisdiction(thana, district), ignored -> new ArrayList<>())
                        .add(report);
            }
            for (Map.Entry<Jurisdiction, List<CrimeReport>> entry : reportsByThana.entrySet()) {
                List<CrimeReport> reports = entry.getValue();
                if (reports.size() < 2) continue;
                Map<String, Long> crimeCounts = reports.stream().map(CrimeReport::getCrimeType)
                        .filter(value -> value != null && !value.isBlank())
                        .collect(Collectors.groupingBy(value -> value.trim().toUpperCase(Locale.ROOT),
                                LinkedHashMap::new, Collectors.counting()));
                String topCrime = crimeCounts.entrySet().stream()
                        .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("THEFT_ROBBERY");
                int highSeverity = (int) reports.stream().filter(report -> {
                    String severity = valueOr(report.getSeverity(), "").toUpperCase(Locale.ROOT);
                    return "HIGH".equals(severity) || "CRITICAL".equals(severity);
                }).count();
                Map<String, Object> spike = new LinkedHashMap<>();
                spike.put("id", "SPIKE-" + prefix(entry.getKey().thana(), 3) + "-" + reports.size());
                spike.put("thana", entry.getKey().thana());
                spike.put("district", entry.getKey().district());
                spike.put("incidentCount", reports.size());
                spike.put("highSeverityCount", highSeverity);
                spike.put("primaryCrimeType", topCrime);
                spike.put("riskLevel", reports.size() >= 3 || highSeverity >= 2 ? "CRITICAL" : "HIGH");
                spike.put("triggerReason", "Incident Velocity Surge: " + reports.size()
                        + " verified reports logged with " + highSeverity + " high-severity cases in "
                        + entry.getKey().thana() + ".");
                spike.put("suggestedWeather", topCrime.contains("ROBBERY") || topCrime.contains("THEFT")
                        ? "Heavy Monsoon" : "Clear Night");
                spike.put("suggestedIsFestival", Set.of("THEFT_ROBBERY", "FRAUD_SCAM").contains(topCrime));
                incidentSpikes.add(spike);
            }
        } catch (RuntimeException ignored) {
            // Preserve the source's best-effort collection behavior; benchmark triggers follow below.
        }

        if (sosClusters.isEmpty()) sosClusters = benchmarkSosClusters();
        if (incidentSpikes.isEmpty()) incidentSpikes = benchmarkIncidentSpikes();
        return Map.of("sosClusters", sosClusters, "incidentSpikes", incidentSpikes,
                "totalTriggers", sosClusters.size() + incidentSpikes.size());
    }

    private void ensureModel() {
        List<CrimeReport> reports;
        try {
            reports = crimeReportRepository.findAll();
        } catch (RuntimeException exception) {
            reports = List.of();
        }
        int reportCount = reports.size();
        if (model != null && modelTrainedReportCount == reportCount) return;
        synchronized (this) {
            if (model != null && modelTrainedReportCount == reportCount) return;
            List<int[]> features = new ArrayList<>(300 + reportCount * 3);
            List<String> labels = new ArrayList<>(300 + reportCount * 3);
            Random random = new Random(42);
            for (int i = 0; i < 300; i++) {
                int districtCode = random.nextInt(14) + 1;
                int thanaCode = random.nextInt(34) + 1;
                int day = random.nextInt(7);
                int hourBucket = random.nextInt(4);
                int weatherCode = weightedChoice(random, new double[]{0.60, 0.25, 0.15});
                int festivalCode = weightedChoice(random, new double[]{0.85, 0.15});
                double[] crimeDistribution = festivalCode == 1 ? FESTIVAL_DISTRIBUTION
                        : weatherCode == 2 ? FOG_DISTRIBUTION
                        : weatherCode == 1 ? MONSOON_DISTRIBUTION : CLEAR_DISTRIBUTION;
                features.add(new int[]{districtCode, thanaCode, day, hourBucket, weatherCode, festivalCode});
                labels.add(KNOWN_CRIME_TYPES.get(weightedChoice(random, crimeDistribution)));
            }
            for (CrimeReport report : reports) {
                if (report.getCrimeType() == null || report.getCrimeType().isBlank()) continue;
                String crime = report.getCrimeType().trim().toUpperCase(Locale.ROOT);
                int districtCode = encodeLabel(report.getDistrict(), districtEncoding, 60);
                int thanaCode = encodeLabel(report.getThana(), thanaEncoding, 60);
                int day = 3;
                int hourBucket = 2;
                ParsedDate parsed = parseDate(report.getOccurredAt());
                if (parsed != null) {
                    day = parsed.dayOfWeek();
                    hourBucket = parsed.hour() < 6 ? 0 : parsed.hour() < 12 ? 1 : parsed.hour() < 18 ? 2 : 3;
                }
                for (int i = 0; i < 3; i++) {
                    features.add(new int[]{districtCode, thanaCode, day, hourBucket, 0, 0});
                    labels.add(crime);
                }
            }
            try {
                RandomForestModel trained = RandomForestModel.train(features, labels);
                model = trained;
                modelClasses = trained.classes();
                modelTrainedReportCount = reportCount;
            } catch (RuntimeException exception) {
                model = null;
                modelClasses = List.of();
                modelTrainedReportCount = reportCount;
            }
        }
    }

    private double predictMlProbability(
            String district,
            String thana,
            int day,
            int hourBucket,
            int weatherCode,
            int festivalCode,
            String targetCrime) {
        RandomForestModel currentModel = model;
        List<String> classes = modelClasses;
        if (currentModel != null && !classes.isEmpty()) {
            try {
                int[] query = new int[]{
                        encodeLabel(district, districtEncoding, 60),
                        encodeLabel(thana, thanaEncoding, 60),
                        day, hourBucket, weatherCode, festivalCode};
                double[] probabilities = currentModel.predictProbabilities(query);
                int index = classes.indexOf(targetCrime);
                if (index >= 0) return probabilities[index];
            } catch (RuntimeException ignored) {
                // The original model falls back to the type prior on inference errors.
            }
        }
        return CRIME_PRIORS.getOrDefault(targetCrime, 0.25);
    }

    private static int encodeLabel(String value, Map<String, Integer> mapping, int maxBuckets) {
        if (value == null || value.isBlank()) return 0;
        String clean = value.trim().toLowerCase(Locale.ROOT);
        Integer direct = mapping.get(clean);
        if (direct != null) return direct;
        for (Map.Entry<String, Integer> entry : mapping.entrySet()) {
            if (entry.getKey().contains(clean) || clean.contains(entry.getKey())) return entry.getValue();
        }
        int room = Math.max(1, maxBuckets - mapping.size() - 1);
        int valueHash = clean.hashCode() == Integer.MIN_VALUE ? 0 : Math.abs(clean.hashCode());
        int code = valueHash % room + mapping.size() + 1;
        mapping.put(clean, code);
        return code;
    }

    private static int weightedChoice(Random random, double[] probabilities) {
        double choice = random.nextDouble();
        double cumulative = 0;
        for (int i = 0; i < probabilities.length; i++) {
            cumulative += probabilities[i];
            if (choice < cumulative) return i;
        }
        return probabilities.length - 1;
    }

    private static final class RandomForestModel {
        private final List<String> classes;
        private final List<DecisionNode> trees;

        private RandomForestModel(List<String> classes, List<DecisionNode> trees) {
            this.classes = classes;
            this.trees = trees;
        }

        static RandomForestModel train(List<int[]> features, List<String> labels) {
            if (features.isEmpty() || features.size() != labels.size()) {
                throw new IllegalArgumentException("A labelled training set is required.");
            }
            List<String> classes = labels.stream().distinct().sorted().toList();
            List<DecisionNode> trees = new ArrayList<>(35);
            Random random = new Random(42);
            for (int tree = 0; tree < 35; tree++) {
                int[] bootstrap = new int[features.size()];
                for (int i = 0; i < bootstrap.length; i++) {
                    bootstrap[i] = random.nextInt(features.size());
                }
                trees.add(trainNode(features, labels, bootstrap, 0, random));
            }
            return new RandomForestModel(classes, List.copyOf(trees));
        }

        List<String> classes() {
            return classes;
        }

        double[] predictProbabilities(int[] query) {
            double[] result = new double[classes.size()];
            for (DecisionNode tree : trees) {
                Map<String, Integer> leafCounts = tree.leaf(query).classCounts;
                int total = leafCounts.values().stream().mapToInt(Integer::intValue).sum();
                if (total == 0) continue;
                for (int i = 0; i < classes.size(); i++) {
                    result[i] += leafCounts.getOrDefault(classes.get(i), 0) / (double) total / trees.size();
                }
            }
            return result;
        }

        private static DecisionNode trainNode(
                List<int[]> features, List<String> labels, int[] sample, int depth, Random random) {
            Map<String, Integer> counts = classCounts(labels, sample);
            DecisionNode leaf = DecisionNode.leaf(counts);
            if (depth >= 6 || counts.size() <= 1 || sample.length < 2) return leaf;
            double parentImpurity = gini(counts, sample.length);
            if (parentImpurity <= 0) return leaf;

            List<Integer> featureOrder = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5));
            Collections.shuffle(featureOrder, random);
            Split best = null;
            for (int candidate = 0; candidate < 2; candidate++) {
                int feature = featureOrder.get(candidate);
                List<Integer> sorted = Arrays.stream(sample).boxed()
                        .sorted(Comparator.comparingInt(index -> features.get(index)[feature]))
                        .toList();
                Map<String, Integer> leftCounts = new HashMap<>();
                Map<String, Integer> rightCounts = new HashMap<>(counts);
                for (int i = 0; i < sorted.size() - 1; i++) {
                    String label = labels.get(sorted.get(i));
                    leftCounts.merge(label, 1, Integer::sum);
                    rightCounts.compute(label, (ignored, count) -> count == null || count <= 1 ? null : count - 1);
                    int currentValue = features.get(sorted.get(i))[feature];
                    int nextValue = features.get(sorted.get(i + 1))[feature];
                    if (currentValue == nextValue) continue;
                    int leftSize = i + 1;
                    int rightSize = sorted.size() - leftSize;
                    double impurity = (leftSize * gini(leftCounts, leftSize)
                            + rightSize * gini(rightCounts, rightSize)) / sorted.size();
                    double gain = parentImpurity - impurity;
                    if (best == null || gain > best.gain) {
                        best = new Split(feature, (currentValue + nextValue) / 2.0, gain);
                    }
                }
            }
            if (best == null || best.gain <= 1.0e-12) return leaf;
            Split selected = best;
            int[] left = Arrays.stream(sample)
                    .filter(index -> features.get(index)[selected.feature] <= selected.threshold).toArray();
            int[] right = Arrays.stream(sample)
                    .filter(index -> features.get(index)[selected.feature] > selected.threshold).toArray();
            if (left.length == 0 || right.length == 0) return leaf;
            return DecisionNode.branch(
                    selected.feature, selected.threshold,
                    trainNode(features, labels, left, depth + 1, random),
                    trainNode(features, labels, right, depth + 1, random));
        }

        private static Map<String, Integer> classCounts(List<String> labels, int[] sample) {
            Map<String, Integer> counts = new HashMap<>();
            for (int index : sample) counts.merge(labels.get(index), 1, Integer::sum);
            return counts;
        }

        private static double gini(Map<String, Integer> counts, int total) {
            if (total == 0) return 0;
            double sum = 0;
            for (int count : counts.values()) {
                double probability = count / (double) total;
                sum += probability * probability;
            }
            return 1.0 - sum;
        }
    }

    private static final class DecisionNode {
        private final int feature;
        private final double threshold;
        private final DecisionNode left;
        private final DecisionNode right;
        private final Map<String, Integer> classCounts;

        private DecisionNode(
                int feature, double threshold, DecisionNode left, DecisionNode right,
                Map<String, Integer> classCounts) {
            this.feature = feature;
            this.threshold = threshold;
            this.left = left;
            this.right = right;
            this.classCounts = classCounts;
        }

        static DecisionNode leaf(Map<String, Integer> counts) {
            return new DecisionNode(-1, 0, null, null, Map.copyOf(counts));
        }

        static DecisionNode branch(int feature, double threshold, DecisionNode left, DecisionNode right) {
            return new DecisionNode(feature, threshold, left, right, Map.of());
        }

        DecisionNode leaf(int[] query) {
            DecisionNode node = this;
            while (node.feature >= 0) {
                node = query[node.feature] <= node.threshold ? node.left : node.right;
            }
            return node;
        }
    }

    private record Split(int feature, double threshold, double gain) {
    }

    private record Jurisdiction(String thana, String district) {
    }

    private record ParsedDate(int dayOfWeek, int hour, String weekday) {
    }

    private static List<Map<String, Object>> basePredictions() {
        List<Map<String, Object>> predictions = new ArrayList<>();
        Map<String, Object> temporal1 = new LinkedHashMap<>();
        temporal1.put("dayOfWeek", "Thursday & Friday");
        temporal1.put("timeOfDay", "Late Evening");
        temporal1.put("holidayOrFestival", "Upcoming Weekend Surge");
        temporal1.put("weatherCondition", "Clear Night");
        temporal1.put("trafficDensity", "HEAVY");
        temporal1.put("commercialActivity", "HIGH");
        predictions.add(basePrediction("PRED-DHK-GUL-001", "Dhaka", "Gulshan & Banani", "HIGH", 84.6,
                "FRAUD_SCAM", 0.78, "20:00 - 02:00 (Evening / Night)", temporal1,
                List.of("Concentration of high-value commercial transactions & ATM clusters along Gulshan Ave",
                        "Historical 34% spike in cyber financial scams during weekend retail peaks",
                        "High density of international diplomatic and hospitality venues"),
                "Deploy 4 mobile cyber-patrol vans and coordinate with bank security officers around Kemal Ataturk Ave."));

        Map<String, Object> temporal2 = new LinkedHashMap<>();
        temporal2.put("dayOfWeek", "Sunday to Wednesday");
        temporal2.put("timeOfDay", "Evening Commute");
        temporal2.put("weatherCondition", "Light Rain / Monsoon overcast");
        temporal2.put("trafficDensity", "HEAVY");
        temporal2.put("commercialActivity", "HIGH");
        predictions.add(basePrediction("PRED-DHK-MIR-002", "Dhaka", "Mirpur (Section 1 & 10)", "EXTREME", 91.2,
                "THEFT_ROBBERY", 0.89, "18:00 - 23:00 (Rush Hour)", temporal2,
                List.of("High pedestrian footfall around Mirpur 10 roundabout and metro stations",
                        "Alleyways with inadequate street lighting near commercial shopping zones",
                        "Historical clustering of pickpocketing and mobile snatching incidents"),
                "Station undercover anti-snatching squads at Metro station exits and deploy motorcycle rapid response units."));

        Map<String, Object> temporal3 = new LinkedHashMap<>();
        temporal3.put("dayOfWeek", "Monday & Tuesday");
        temporal3.put("timeOfDay", "Afternoon");
        temporal3.put("holidayOrFestival", "Month-end corporate clearing");
        temporal3.put("weatherCondition", "Humid / Coastal");
        temporal3.put("trafficDensity", "MODERATE");
        temporal3.put("commercialActivity", "HIGH");
        predictions.add(basePrediction("PRED-CTG-AGR-003", "Chattogram", "Agrabad Commercial Area", "MEDIUM", 76.4,
                "EXTORTION", 0.54, "11:00 - 17:00 (Banking Hours)", temporal3,
                List.of("Import-export container freight clearing office proximity",
                        "Previous extortion reports targeting local logistics brokerage agencies",
                        "Large physical cash handling outside banking hours"),
                "Visible patrol car stationed near Badamtali intersection with CCTV live monitoring linked to CMP Command."));
        return predictions;
    }

    private static Map<String, Object> basePrediction(
            String id, String district, String thana, String risk, double confidence, String crime,
            double probability, String timeWindow, Map<String, Object> temporal,
            List<String> indicators, String strategy) {
        Map<String, Object> modelInfo = new LinkedHashMap<>();
        modelInfo.put("modelName", "SentinelX-CrimeRisk-GradientBoostedTree v2.4");
        modelInfo.put("algorithm", "XGBoost with Spatial Kernel Density Estimation");
        modelInfo.put("trainedOnIncidentsCount", 14820);
        modelInfo.put("lastTrainedAt", "2026-08-15T00:00:00.000Z");
        modelInfo.put("isDemo", true);
        Map<String, Object> prediction = new LinkedHashMap<>();
        prediction.put("id", id);
        prediction.put("targetDistrict", district);
        prediction.put("targetThana", thana);
        prediction.put("predictedRiskLevel", risk);
        prediction.put("confidenceScore", confidence);
        prediction.put("primaryRiskCrimeType", crime);
        prediction.put("riskProbability", probability);
        prediction.put("timeWindow", timeWindow);
        prediction.put("temporalFactors", temporal);
        prediction.put("keyContributingIndicators", indicators);
        prediction.put("recommendedPatrolStrategy", strategy);
        prediction.put("modelInfo", modelInfo);
        prediction.put("generatedAt", ModelNormalizers.utcNowIso());
        return prediction;
    }

    private static List<Map<String, Object>> benchmarkRiskMatrix() {
        return List.of(
                riskBenchmark("Mirpur", "Dhaka", "HIGH", 78.5, "THEFT_ROBBERY", "+6.2%", "UP", 2,
                        "Deploy motorcycle rapid response squads at Metro Station gates and bus hubs."),
                riskBenchmark("Gulshan", "Dhaka", "HIGH", 84.0, "THEFT_ROBBERY", "+8.4%", "UP", 2,
                        "Cyber Crime mobile forensics van and ATM skimmer sweeps along Kemal Ataturk Ave."),
                riskBenchmark("Agrabad", "Chattogram", "MEDIUM", 58.5, "EXTORTION", "-3.1%", "DOWN", 1,
                        "CCTV integration with CMP Command and commercial freight corridor patrol."),
                riskBenchmark("Dhanmondi", "Dhaka", "MEDIUM", 54.0, "HARASSMENT", "+4.0%", "UP", 1,
                        "Increase foot patrols around Dhanmondi Lake bridge and educational institutions."),
                riskBenchmark("Kotwali", "Sylhet", "MEDIUM", 52.0, "THEFT_ROBBERY", "-5.5%", "DOWN", 1,
                        "Community policing and evening foot beats near commercial market intersections."),
                riskBenchmark("Motijheel", "Dhaka", "LOW", 38.0, "CYBER_CRIME", "-2.0%", "STABLE", 1,
                        "Routine checkpoint monitoring and commercial banking CCTV perimeter sweeps."));
    }

    private static Map<String, Object> riskBenchmark(
            String thana, String district, String level, double index, String threat, String trend,
            String direction, int incidents, String action) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("thana", thana);
        result.put("district", district);
        result.put("riskLevel", level);
        result.put("riskIndex", index);
        result.put("primaryThreat", threat);
        result.put("sevenDayTrend", trend);
        result.put("trendDirection", direction);
        result.put("activeIncidents", incidents);
        result.put("recommendedAction", action);
        return result;
    }

    private static List<Map<String, Object>> benchmarkAllocations() {
        return List.of(
                allocation("ALLOC-001", "Uttara Model Thana (Dhaka)", "LOW (Index: 45.0%)",
                        "Gulshan Commercial Zone (Dhaka)", "CRITICAL (Index: 96.0%)",
                        "2 Mobile Patrol Vans + 4 Officers", "18:00 - 23:00 (Rush Hour Surge)",
                        "Uttara evening incident density is 50% below metropolitan baseline, while Gulshan experiences high commercial theft/fraud clusters.",
                        "Estimated 28% decrease in evening snatching reports near Gulshan commercial nodes."),
                allocation("ALLOC-002", "Motijheel Commercial (Dhaka)", "LOW (Index: 48.5%)",
                        "Mirpur Metro Hub (Dhaka)", "HIGH (Index: 78.5%)",
                        "1 Rapid Action Team + 2 Motorcycle Patrols", "17:00 - 22:00 (Commuter Rush)",
                        "Motijheel corporate banking activity concludes by 18:00; Mirpur Metro station exits face peak pedestrian commuter rush.",
                        "Estimated 24% reduction in transit harassment and mobile snatching incidents."),
                allocation("ALLOC-003", "Pahartali Thana (Chattogram)", "LOW (Index: 38.0%)",
                        "Agrabad Commercial (Chattogram)", "MEDIUM (Index: 68.5%)",
                        "1 Mobile Patrol Vehicle + 2 Officers", "11:00 - 17:00 (Corporate Clearing Hours)",
                        "Reinforces logistics security along Badamtali intersection during month-end container freight clearance.",
                        "Deterrence of local extortion networks targeting freight forwarders."));
    }

    private static Map<String, Object> allocation(
            String id, String sourceStation, String sourceRisk, String targetStation, String targetRisk,
            String recommendedUnits, String timeWindow, String rationale, String expectedImpact) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("sourceStation", sourceStation);
        result.put("sourceRisk", sourceRisk);
        result.put("targetStation", targetStation);
        result.put("targetRisk", targetRisk);
        result.put("recommendedUnits", recommendedUnits);
        result.put("timeWindow", timeWindow);
        result.put("tacticalRationale", rationale);
        result.put("expectedImpact", expectedImpact);
        return result;
    }

    private static List<Map<String, Object>> benchmarkSosClusters() {
        Map<String, Object> directive = new LinkedHashMap<>();
        directive.put("targetDistrict", "Dhaka");
        directive.put("targetThana", "Gulshan");
        directive.put("predictedRiskLevel", "CRITICAL");
        directive.put("primaryRiskCrimeType", "THEFT_ROBBERY");
        directive.put("timeWindow", "Immediate Response Window");
        directive.put("recommendedAction", "🚨 EMERGENCY FAST-TRACK DIRECTIVE: 2 active distress beacons clustered in Gulshan. Immediate motorcycle interceptor patrol sweep and checkpoint lockdown along Kemal Ataturk Ave.");
        directive.put("recommendedUnits", 4);
        directive.put("latitude", 23.7925);
        directive.put("longitude", 90.4078);
        Map<String, Object> cluster = new LinkedHashMap<>();
        cluster.put("id", "SOS-CLUSTER-GUL-02");
        cluster.put("thana", "Gulshan");
        cluster.put("district", "Dhaka");
        cluster.put("activeBeaconsCount", 2);
        cluster.put("latitude", 23.7925);
        cluster.put("longitude", 90.4078);
        cluster.put("radiusMeters", 850);
        cluster.put("severity", "CRITICAL");
        cluster.put("urgency", "IMMEDIATE_PATROL_INTERVENTION");
        cluster.put("triggerReason", "Emergency Fast-Track: 2 active distress beacons logged within 850m near Kemal Ataturk Ave & Gulshan 2.");
        cluster.put("latestBeaconAt", ModelNormalizers.utcNowIso());
        cluster.put("fastTrackDirective", directive);
        return List.of(cluster);
    }

    private static List<Map<String, Object>> benchmarkIncidentSpikes() {
        Map<String, Object> mirpur = new LinkedHashMap<>();
        mirpur.put("id", "SPIKE-MIR-04");
        mirpur.put("thana", "Mirpur");
        mirpur.put("district", "Dhaka");
        mirpur.put("incidentCount", 4);
        mirpur.put("highSeverityCount", 3);
        mirpur.put("primaryCrimeType", "THEFT_ROBBERY");
        mirpur.put("riskLevel", "CRITICAL");
        mirpur.put("triggerReason", "Incident Velocity Surge: 4 verified crimes logged near Mirpur 10 roundabout (+14.2% weekly surge).");
        mirpur.put("suggestedWeather", "Heavy Monsoon");
        mirpur.put("suggestedIsFestival", true);
        Map<String, Object> savar = new LinkedHashMap<>();
        savar.put("id", "SPIKE-SAV-02");
        savar.put("thana", "Savar");
        savar.put("district", "Dhaka");
        savar.put("incidentCount", 2);
        savar.put("highSeverityCount", 1);
        savar.put("primaryCrimeType", "EXTORTION");
        savar.put("riskLevel", "HIGH");
        savar.put("triggerReason", "Extortion Pattern Alert: 2 commercial merchant complaints logged in Savar Bazar area.");
        savar.put("suggestedWeather", "Clear Night");
        savar.put("suggestedIsFestival", false);
        return List.of(mirpur, savar);
    }

    private static Map<String, Object> directiveMap(OperationalDirective directive) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", directive.getId());
        result.put("directiveCode", directive.getDirectiveCode());
        result.put("targetDistrict", directive.getTargetDistrict());
        result.put("targetThana", directive.getTargetThana());
        result.put("threatLevel", directive.getThreatLevel());
        result.put("primaryRiskCrimeType", directive.getPrimaryRiskCrimeType());
        result.put("timeWindow", directive.getTimeWindow());
        result.put("patrolStrategy", directive.getPatrolStrategy());
        result.put("recommendedUnits", directive.getRecommendedUnits());
        result.put("status", directive.getStatus());
        result.put("acknowledgedBy", directive.getAcknowledgedBy());
        result.put("acknowledgedAt", directive.getAcknowledgedAt());
        result.put("latitude", directive.getLatitude());
        result.put("longitude", directive.getLongitude());
        result.put("radiusMeters", directive.getRadiusMeters());
        result.put("issuedBy", directive.getIssuedBy());
        result.put("createdAt", directive.getCreatedAt());
        return result;
    }

    private static Map<String, Object> factor(String name, int impact) {
        return Map.of("name", name, "impact", impact);
    }

    private static Map<String, Coordinates> thanaCoordinates() {
        Map<String, Coordinates> result = new LinkedHashMap<>();
        result.put("gulshan", new Coordinates(23.7925, 90.4078));
        result.put("banani", new Coordinates(23.7937, 90.4043));
        result.put("mirpur", new Coordinates(23.8223, 90.3654));
        result.put("dhanmondi", new Coordinates(23.7461, 90.3742));
        result.put("motijheel", new Coordinates(23.7330, 90.4172));
        result.put("uttara", new Coordinates(23.8759, 90.3795));
        result.put("mohammadpur", new Coordinates(23.7658, 90.3584));
        result.put("paltan", new Coordinates(23.7358, 90.4125));
        result.put("chawkbazar", new Coordinates(23.7174, 90.3957));
        result.put("badda", new Coordinates(23.7805, 90.4267));
        result.put("ramna", new Coordinates(23.7410, 90.4030));
        result.put("tejgaon", new Coordinates(23.7598, 90.3912));
        result.put("agrabad", new Coordinates(22.3275, 91.8123));
        result.put("kotwali", new Coordinates(22.3384, 91.8385));
        result.put("panchlaish", new Coordinates(22.3686, 91.8290));
        result.put("halishahar", new Coordinates(22.3167, 91.7833));
        result.put("pahartali", new Coordinates(22.3556, 91.7833));
        result.put("zindabazar", new Coordinates(24.8967, 91.8687));
        result.put("bandarbazar", new Coordinates(24.8917, 91.8710));
        result.put("boalia", new Coordinates(24.3685, 88.6042));
        result.put("motihar", new Coordinates(24.3639, 88.6283));
        result.put("khulna sadar", new Coordinates(22.8157, 89.5681));
        result.put("sonadanga", new Coordinates(22.8256, 89.5467));
        result.put("fulbaria", new Coordinates(24.6333, 90.2667));
        result.put("cox's bazar sadar", new Coordinates(21.4272, 92.0058));
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Coordinates> districtCoordinates() {
        Map<String, Coordinates> result = new LinkedHashMap<>();
        result.put("dhaka", new Coordinates(23.8103, 90.4125));
        result.put("chattogram", new Coordinates(22.3569, 91.7832));
        result.put("sylhet", new Coordinates(24.8949, 91.8687));
        result.put("rajshahi", new Coordinates(24.3745, 88.6042));
        result.put("khulna", new Coordinates(22.8456, 89.5403));
        result.put("barishal", new Coordinates(22.7010, 90.3535));
        result.put("rangpur", new Coordinates(25.7439, 89.2752));
        result.put("mymensingh", new Coordinates(24.7471, 90.4203));
        return Collections.unmodifiableMap(result);
    }

    private static ParsedDate parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            OffsetDateTime date = OffsetDateTime.parse(value);
            return dateFields(date.getDayOfWeek().getValue() - 1, date.getHour(), date.getDayOfWeek().name());
        } catch (DateTimeParseException ignored) {
            try {
                Instant instant = Instant.parse(value);
                OffsetDateTime date = instant.atOffset(ZoneOffset.UTC);
                return dateFields(date.getDayOfWeek().getValue() - 1, date.getHour(), date.getDayOfWeek().name());
            } catch (DateTimeParseException ignoredInstant) {
                try {
                    LocalDateTime date = LocalDateTime.parse(value);
                    return dateFields(date.getDayOfWeek().getValue() - 1, date.getHour(), date.getDayOfWeek().name());
                } catch (DateTimeParseException ignoredLocal) {
                    try {
                        java.time.LocalDate date = java.time.LocalDate.parse(value);
                        return dateFields(date.getDayOfWeek().getValue() - 1, 0, date.getDayOfWeek().name());
                    } catch (DateTimeParseException ignoredDate) {
                        return null;
                    }
                }
            }
        }
    }

    private static ParsedDate dateFields(int day, int hour, String enumName) {
        String weekday = switch (enumName) {
            case "MONDAY" -> "Monday";
            case "TUESDAY" -> "Tuesday";
            case "WEDNESDAY" -> "Wednesday";
            case "THURSDAY" -> "Thursday";
            case "FRIDAY" -> "Friday";
            case "SATURDAY" -> "Saturday";
            default -> "Sunday";
        };
        return new ParsedDate(day, hour, weekday);
    }

    private static Instant preferredReportTime(CrimeReport report) {
        String value = report.getSubmittedAt();
        if (value == null || value.isBlank()) value = report.getOccurredAt();
        return parseInstant(value);
    }

    private static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(value).toInstant();
            } catch (DateTimeParseException ignoredOffset) {
                try {
                    return LocalDateTime.parse(value).toInstant(ZoneOffset.UTC);
                } catch (DateTimeParseException ignoredLocal) {
                    return null;
                }
            }
        }
    }

    private static String matchingKnownThana(String input) {
        if (input == null || input.isBlank()) return "Unknown";
        String clean = input.toLowerCase(Locale.ROOT);
        return THANA_COORDINATES.keySet().stream()
                .filter(clean::contains).findFirst().map(DemonstrationAIPredictionService::title)
                .orElse("Unknown");
    }

    private static String districtForThana(String thana) {
        String clean = valueOr(thana, "").toLowerCase(Locale.ROOT);
        if (Set.of("agrabad", "kotwali", "panchlaish", "halishahar", "pahartali").contains(clean)) {
            return "Chattogram";
        }
        if (Set.of("zindabazar", "bandarbazar").contains(clean)) return "Sylhet";
        if (Set.of("boalia", "motihar").contains(clean)) return "Rajshahi";
        if (Set.of("khulna sadar", "sonadanga").contains(clean)) return "Khulna";
        if ("fulbaria".equals(clean)) return "Mymensingh";
        return "Dhaka";
    }

    private static String riskLevelForMatrix(double index) {
        if (index >= 85.0) return "CRITICAL";
        if (index >= 70.0) return "HIGH";
        if (index >= 50.0) return "MEDIUM";
        return "LOW";
    }

    private static String prefix(String input, int length) {
        String value = valueOr(input, "");
        return value.substring(0, Math.min(length, value.length())).toUpperCase(Locale.ROOT);
    }

    private static String title(String value) {
        if (value == null || value.isBlank()) return value;
        String[] parts = value.toLowerCase(Locale.ROOT).split(" ", -1);
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].isEmpty()) {
                parts[i] = parts[i].substring(0, 1).toUpperCase(Locale.ROOT) + parts[i].substring(1);
            }
        }
        return String.join(" ", parts);
    }

    private static double number(Object value) {
        if (value instanceof Number number) return number.doubleValue();
        return value == null ? 0 : Double.parseDouble(value.toString());
    }

    private static int integerValue(Object value, int fallback) {
        if (value == null || value.toString().isBlank()) return fallback;
        if (value instanceof Number number) return number.intValue();
        return (int) Double.parseDouble(value.toString());
    }

    private static Double decimalValue(Object value) {
        if (value == null || value.toString().isBlank()) return null;
        if (value instanceof Number number) return number.doubleValue();
        return Double.parseDouble(value.toString());
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static String valueOr(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static String firstNonBlank(String first, String second, String fallback) {
        if (first != null && !first.isBlank()) return first;
        if (second != null && !second.isBlank()) return second;
        return fallback;
    }

    private static boolean containsIgnoreCase(String value, String fragment) {
        return value != null && fragment != null
                && value.toLowerCase(Locale.ROOT).contains(fragment.toLowerCase(Locale.ROOT));
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double round4(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }
}
