package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.BarcodeVerification;
import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.CrimeReport;
import bd.sentinelx.persistence.entity.EmergencyAlert;
import bd.sentinelx.persistence.entity.ShopReputation;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.persistence.repository.BarcodeVerificationRepository;
import bd.sentinelx.persistence.repository.ConsumerComplaintRepository;
import bd.sentinelx.persistence.repository.CrimeReportRepository;
import bd.sentinelx.persistence.repository.EmergencyAlertRepository;
import bd.sentinelx.persistence.repository.ShopReputationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class ChatbotService {
    private static final List<String> MODELS = List.of(
            "gemini-2.5-flash", "gemini-2.0-flash",
            "gemini-2.0-flash-lite", "gemini-1.5-flash");
    private static final Pattern CASE_CODE = Pattern.compile(
            "\\b(CR-[A-Z0-9-]+|GD-[A-Z0-9-]+|DNCRP-[A-Z0-9-]+)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BARCODE = Pattern.compile("\\b(\\d{10,14})\\b");
    private static final Pattern NUMBER = Pattern.compile(
            "\\b(\\d{2,6}(?:,\\d{3})*(?:\\.\\d+)?)\\b");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, double[]> GEO_DISTRICTS = loadGeo("districts");
    private static final Map<String, double[]> GEO_THANAS = loadGeo("thanas");
    private static final Map<String, String[]> THANAS = Map.ofEntries(
            Map.entry("uttara", new String[]{"Dhaka", "Uttara"}),
            Map.entry("gulshan", new String[]{"Dhaka", "Gulshan"}),
            Map.entry("dhanmondi", new String[]{"Dhaka", "Dhanmondi"}),
            Map.entry("mirpur", new String[]{"Dhaka", "Mirpur"}),
            Map.entry("motijheel", new String[]{"Dhaka", "Motijheel"}),
            Map.entry("tejgaon", new String[]{"Dhaka", "Tejgaon"}),
            Map.entry("banani", new String[]{"Dhaka", "Banani"}),
            Map.entry("badda", new String[]{"Dhaka", "Badda"}),
            Map.entry("vatara", new String[]{"Dhaka", "Vatara"}),
            Map.entry("mohammadpur", new String[]{"Dhaka", "Mohammadpur"}),
            Map.entry("shahbagh", new String[]{"Dhaka", "Shahbagh"}),
            Map.entry("ramna", new String[]{"Dhaka", "Ramna"}),
            Map.entry("paltan", new String[]{"Dhaka", "Paltan"}),
            Map.entry("khilgaon", new String[]{"Dhaka", "Khilgaon"}),
            Map.entry("jatrabari", new String[]{"Dhaka", "Jatrabari"}),
            Map.entry("kotwali", new String[]{"Chattogram", "Kotwali"}),
            Map.entry("panchlaish", new String[]{"Chattogram", "Panchlaish"}),
            Map.entry("pahartali", new String[]{"Chattogram", "Pahartali"}),
            Map.entry("halishahar", new String[]{"Chattogram", "Halishahar"}),
            Map.entry("agrabad", new String[]{"Chattogram", "Double Mooring"}),
            Map.entry("sylhet", new String[]{"Sylhet", "Sylhet Kotwali"}),
            Map.entry("rajshahi", new String[]{"Rajshahi", "Boalia"}),
            Map.entry("khulna", new String[]{"Khulna", "Khulna Kotwali"}));

    private final CrimeReportRepository crimeReports;
    private final ConsumerComplaintRepository complaints;
    private final EmergencyAlertRepository emergencyAlerts;
    private final ShopReputationRepository shops;
    private final BarcodeVerificationRepository barcodeRegistry;
    private final GeminiHttpGateway geminiGateway;
    private final String primaryKey;
    private final String backupKey;
    private final String configuredModel;

    public ChatbotService(
            CrimeReportRepository crimeReports,
            ConsumerComplaintRepository complaints,
            EmergencyAlertRepository emergencyAlerts,
            ShopReputationRepository shops,
            BarcodeVerificationRepository barcodeRegistry,
            GeminiHttpGateway geminiGateway,
            @Value("${GEMINI_API_KEY:}") String primaryKey,
            @Value("${GEMINI_API_KEY_BACKUP:}") String backupKey,
            @Value("${GEMINI_MODEL:gemini-2.5-flash}") String configuredModel) {
        this.crimeReports = crimeReports;
        this.complaints = complaints;
        this.emergencyAlerts = emergencyAlerts;
        this.shops = shops;
        this.barcodeRegistry = barcodeRegistry;
        this.geminiGateway = geminiGateway;
        this.primaryKey = trim(primaryKey);
        this.backupKey = trim(backupKey);
        this.configuredModel = trim(configuredModel).isEmpty()
                ? "gemini-2.5-flash" : trim(configuredModel);
    }

    public Map<String, Object> processMessage(
            User user,
            String message,
            List<Map<String, Object>> history) {
        String clean = message == null ? "" : message.strip();
        if (clean.isEmpty()) {
            return response(
                    "Hello! I am the **SentinelX AI Civic & Legal Copilot**. How can I assist you today?",
                    "SentinelX Local NLU",
                    List.of(),
                    List.of("Track my latest case",
                            "Shop overcharged me above MRP",
                            "Verify barcode 8901030491024",
                            "How does the 25% DNCRP reward work?"));
        }
        Map<String, Object> context = gatherLiveContext(user, clean);
        List<Map<String, Object>> actions = extractActions(clean, context);
        GeminiReply gemini = tryGemini(user, clean, history == null ? List.of() : history, context);
        if (gemini != null) {
            return response(gemini.text(), "Sentinel Prime Civic & Legal Intelligence",
                    actions, suggestions(clean, actions));
        }
        return response(generateLocalRag(user, clean, context, actions),
                "Sentinel Prime Civic & Legal Intelligence",
                actions, suggestions(clean, actions));
    }

    private Map<String, Object> gatherLiveContext(User user, String message) {
        String now = ModelNormalizers.utcNowIso();
        String lower = message.toLowerCase(Locale.ROOT);
        List<Map<String, Object>> reports = crimeReports.findAll().stream()
                .filter(r -> user.getId().equals(r.getReporterId()))
                .sorted(Comparator.comparing(CrimeReport::getSubmittedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(5).map(this::crimeContext).toList();
        List<Map<String, Object>> complaints = this.complaints.findAll().stream()
                .filter(c -> user.getId().equals(c.getComplainantId()))
                .sorted(Comparator.comparing(ConsumerComplaint::getSubmittedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(5).map(this::complaintContext).toList();
        List<Map<String, Object>> alerts = emergencyAlerts.findAll().stream()
                .filter(a -> Boolean.TRUE.equals(a.getIsActive()))
                .filter(a -> a.getExpirationTime() != null && a.getExpirationTime().compareTo(now) > 0)
                .sorted(Comparator.comparing(EmergencyAlert::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(3).map(this::alertContext).toList();

        Map<String, Object> matchedReport = null;
        Map<String, Object> matchedComplaint = null;
        Matcher code = CASE_CODE.matcher(message);
        if (code.find()) {
            String value = code.group(1).toUpperCase(Locale.ROOT);
            if (value.startsWith("DNCRP-")) {
                matchedComplaint = this.complaints.findAll().stream()
                        .filter(c -> value.equalsIgnoreCase(c.getTrackingNumber()))
                        .findFirst().map(this::complaintContext).orElse(null);
            } else {
                matchedReport = crimeReports.findAll().stream()
                        .filter(r -> value.equalsIgnoreCase(r.getCaseId()))
                        .findFirst().map(this::crimeContext).orElse(null);
            }
        }

        String barcodeValue = null;
        Map<String, Object> matchedBarcode = null;
        Matcher barcode = BARCODE.matcher(message);
        if (barcode.find()) {
            barcodeValue = barcode.group(1);
            matchedBarcode = barcodeRegistry.findById(barcodeValue)
                    .map(this::barcodeContext).orElse(null);
        }

        Map<String, Object> matchedShop = null;
        for (ShopReputation shop : shops.findAll()) {
            String name = trim(shop.getShopName()).toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && (lower.contains(name) || shopWordMatches(lower, name))) {
                matchedShop = shopContext(shop);
                break;
            }
        }

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("my_reports", reports);
        context.put("my_complaints", complaints);
        context.put("active_alerts", alerts);
        context.put("matched_report", matchedReport);
        context.put("matched_complaint", matchedComplaint);
        context.put("matched_barcode", matchedBarcode);
        context.put("queried_barcode_str", barcodeValue);
        context.put("matched_shop", matchedShop);
        return context;
    }

    private boolean shopWordMatches(String message, String shopName) {
        for (String word : shopName.split("\\s+")) {
            if (word.length() >= 5
                    && !List.of("store", "super", "shop", "market", "bazaar").contains(word)
                    && message.contains(word)) return true;
        }
        return false;
    }

    private List<Map<String, Object>> extractActions(
            String message,
            Map<String, Object> context) {
        List<Map<String, Object>> actions = new ArrayList<>();
        String lower = message.toLowerCase(Locale.ROOT);
        if (any(lower, "robbery happening", "attacking", "kidnap", "gun", "fire hazard",
                "help me now", "emergency sos", "life in danger", "বাঁচাও", "ছিনতাই",
                "ডাকাতি", "বিপদ", "আগুন")) {
            actions.add(Map.of(
                    "type", "EMERGENCY_SOS_CARD",
                    "title", "Immediate Threat Detected — Dispatch SOS",
                    "description", "Click below to open the Emergency SOS Beacon and transmit your live GPS coordinates to the nearest Police Station immediately.",
                    "activeAlerts", ((List<?>) context.getOrDefault("active_alerts", List.of())).stream().limit(2).toList()));
        }

        Map<String, Object> matchedComplaint = cast(context.get("matched_complaint"));
        Map<String, Object> matchedReport = cast(context.get("matched_report"));
        if (matchedComplaint != null) {
            actions.add(complaintCard(matchedComplaint));
        } else if (matchedReport != null) {
            actions.add(crimeCard(matchedReport));
        } else if (any(lower, "track", "status", "my case", "my complaint", "my report",
                "latest case", "সর্বশেষ", "অবস্থা", "কেস", "কমপ্লেইন", "জিডি")) {
            List<Map<String, Object>> cs =
                    castList(context.getOrDefault("my_complaints", List.of()));
            for (Map<String, Object> complaint : cs.stream().limit(2).toList()) {
                actions.add(complaintCard(complaint));
            }
            List<Map<String, Object>> rs =
                    castList(context.getOrDefault("my_reports", List.of()));
            for (Map<String, Object> report : rs.stream().limit(2).toList()) {
                actions.add(crimeCard(report));
            }
        }

        Object barcodeValue = context.get("queried_barcode_str");
        if (barcodeValue != null) {
            Map<String, Object> card = new LinkedHashMap<>();
            card.put("type", "BARCODE_VERIFICATION_CARD");
            card.put("barcode", barcodeValue.toString());
            Object product = context.get("matched_barcode");
            card.put("found", product != null);
            card.put("product", product);
            actions.add(card);
        }

        List<Double> numbers = new ArrayList<>();
        Matcher number = NUMBER.matcher(message);
        while (number.find()) {
            String raw = number.group(1).replace(",", "");
            if (raw.length() < 10) {
                try { numbers.add(Double.parseDouble(raw)); } catch (NumberFormatException ignored) {}
            }
        }
        String[] jurisdiction = detectJurisdiction(lower);
        String district = jurisdiction[0];
        String thana = jurisdiction[1];

        if (any(lower, "mrp", "overcharge", "price", "expired", "adulterat", "fake",
                "counterfeit", "weight", "short weight", "shop", "store", "pharmacy",
                "superstore", "dncrp", "reward", "25%", "fine", "বেশি দাম", "নকল",
                "ভেজাল", "ভোক্তা", "মেয়াদ")) {
            double mrp = 0;
            double paid = 0;
            if (numbers.size() >= 2) {
                List<Double> firstTwo = numbers.subList(0, 2).stream().sorted().toList();
                mrp = firstTwo.get(0);
                paid = firstTwo.get(1);
            } else if (numbers.size() == 1) {
                paid = numbers.get(0);
                mrp = round(paid * 0.8);
            }
            String issue = "PRICE_GOUGING";
            if (any(lower, "expir", "date", "medicine", "মেয়াদ")) issue = "EXPIRED_GOODS";
            else if (any(lower, "weight", "gram", "kg", "liter", "scale", "ওজন")) issue = "WEIGHT_MEASUREMENT_FRAUD";
            else if (any(lower, "fake", "counterfeit", "duplicate", "নকল")) issue = "COUNTERFEIT_PRODUCT";
            else if (any(lower, "adulterat", "chemical", "hygiene", "rotten", "ভেজাল")) issue = "ADULTERATION";

            String shopName = "Reported Merchant Store";
            Map<String, Object> matchedShop = cast(context.get("matched_shop"));
            if (matchedShop != null) {
                shopName = String.valueOf(matchedShop.get("shopName"));
            } else {
                Matcher shop = Pattern.compile(
                        "(?:at|from|shop|store)\\s+([A-Z][A-Za-z0-9\\s&-]{2,30})",
                        Pattern.CASE_INSENSITIVE).matcher(message);
                if (shop.find()) shopName = shop.group(1).trim();
            }
            if (mrp > 0 && paid > mrp) {
                double overcharge = round(paid - mrp);
                double fine = overcharge >= 200 ? 50000 : 20000;
                Map<String, Object> reward = new LinkedHashMap<>();
                reward.put("type", "REWARD_CALCULATOR_CARD");
                reward.put("mrp", mrp);
                reward.put("pricePaid", paid);
                reward.put("overcharge", overcharge);
                reward.put("estimatedFine", fine);
                reward.put("statutoryReward25", round(fine * 0.25));
                reward.put("lawSection", "Section 40 & Section 76(4) of DNCRP Act 2009");
                actions.add(reward);
            }
            if (any(lower, "expir", "date", "medicine", "মেয়াদ")) {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("shopName", shopName);
                payload.put("shopDistrict", district);
                payload.put("shopThana", thana);
                payload.put("shopAddress", thana + ", " + district);
                payload.put("productName", "Consumer Retail Product");
                payload.put("issueType", issue);
                payload.put("mrp", mrp > 0 ? String.valueOf((int) mrp) : "1850");
                payload.put("pricePaid", paid > 0 ? String.valueOf((int) paid) : "2450");
                payload.put("description", message);
                actions.add(Map.of("type", "PREFILL_CONSUMER_COMPLAINT", "payload", payload));
            }
        } else if (any(lower, "crime", "police", "report", "gd", "general diary", "thana",
                "theft", "stolen", "robbery", "mugged", "snatch", "extortion", "harass",
                "assault", "cyber", "scam", "fraud", "hacked", "bkash", "nagad", "threat",
                "চুরি", "ছিনতাই", "হুমকি", "হ্যাকিং", "প্রতারণা", "জিডি", "পুলিশ")
                && actions.stream().noneMatch(a -> "CASE_STATUS_CARD".equals(a.get("type")))) {
            String crime = "THEFT_ROBBERY";
            String severity = "MEDIUM";
            if (any(lower, "cyber", "scam", "fraud", "bkash", "nagad", "hack", "phish",
                    "হ্যাকিং", "প্রতারণা")) crime = "FRAUD_SCAM";
            else if (any(lower, "extort", "ransom", "চাঁদাবাজি")) crime = "EXTORTION";
            else if (any(lower, "assault", "harass", "threat", "হুমকি", "হামলা")) {
                crime = "ASSAULT";
                severity = "HIGH";
            } else if (any(lower, "harass", "stalk", "threat", "হুমকি")) crime = "HARASSMENT";

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("crimeType", crime);
            payload.put("severity", severity);
            payload.put("district", district);
            payload.put("thana", thana);
            payload.put("locationName", thana + ", " + district);
            payload.put("title", "Reported " + titleCase(crime.replace('_', ' '))
                    + " Incident in " + thana);
            payload.put("description", message);
            actions.add(Map.of("type", "PREFILL_CRIME_REPORT", "payload", payload));
        }
        return actions;
    }

    private Map<String, Object> complaintCard(Map<String, Object> c) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("type", "CASE_STATUS_CARD");
        card.put("caseType", "CONSUMER");
        card.put("id", c.get("id"));
        card.put("trackingNumber", c.get("trackingNumber"));
        card.put("title", c.get("shopName") + " — " + c.get("productName"));
        card.put("status", c.get("status"));
        card.put("workflowQueue", value(c.get("workflowQueue"), "INTAKE"));
        card.put("assignedOfficer", value(c.get("assignedOfficerName"), "DNCRP Intake Cell"));
        card.put("latestNote", latestNote(c, "Registered in DNCRP queue."));
        return card;
    }

    private Map<String, Object> crimeCard(Map<String, Object> r) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("type", "CASE_STATUS_CARD");
        card.put("caseType", "CRIME");
        card.put("id", r.get("id"));
        card.put("trackingNumber", r.get("caseId"));
        card.put("title", r.get("title"));
        card.put("status", r.get("status"));
        card.put("workflowQueue", value(r.get("workflowQueue"), "INTAKE"));
        card.put("assignedOfficer", firstNonBlank(
                r.get("assignedOfficerName"), r.get("assignedStation"), "Thana Duty Officer"));
        card.put("latestNote", "Logged in Police GD registry.");
        return card;
    }

    private GeminiReply tryGemini(
            User user,
            String message,
            List<Map<String, Object>> history,
            Map<String, Object> context) {
        List<String> keys = new ArrayList<>();
        if (!primaryKey.isBlank()) keys.add(primaryKey);
        if (!backupKey.isBlank() && !backupKey.equals(primaryKey)) keys.add(backupKey);
        if (keys.isEmpty()) return null;

        String subject = roleSubject(user);
        String prompt =
                "You are Sentinel Prime, the SentinelX AI Civic & Legal Copilot assisting "
                        + subject + " in Bangladesh.\n"
                        + "Authenticated role: " + value(user.getRole(), "CITIZEN") + ".\n"
                        + "You MUST answer using grounded knowledge of the SentinelX platform and Bangladesh Law:\n"
                        + "1. HOW TO FILE A CRIME REPORT / POLICE GD ON SENTINELX (5-Step Wizard in 'Report Crime' tab):\n"
                        + "   - Step 1 (Incident & Severity): Select Crime Category (THEFT_ROBBERY, FRAUD_SCAM, EXTORTION, ASSAULT, HARASSMENT, CYBER_CRIME) and Severity (LOW, MEDIUM, HIGH, CRITICAL).\n"
                        + "   - Step 2 (Location & Jurisdiction): Choose Division -> District -> Thana (routes directly to that Police Station's Duty/Intake Officer) and incident timestamp.\n"
                        + "   - Step 3 (Headline & Anonymous Shield): Enter incident narrative and optionally enable 'Request Identity Confidentiality' (Anonymous Whistleblower Protection).\n"
                        + "   - Step 4 (Evidence Upload): Upload photos, screenshots, or documents.\n"
                        + "   - Step 5 (Review & Official GD Docket): Submit to receive an official GD Docket ID (e.g. CR-DHA-2026-XXXX) and live 2-way Officer Inquiry Chat.\n"
                        + "2. HOW TO FILE A DNCRP CONSUMER DISPUTE ON SENTINELX (5-Step Wizard in 'Consumer Dispute' tab):\n"
                        + "   - Step 1 (Merchant): Enter Shop Name, Trade License/BIN, District, and Thana.\n"
                        + "   - Step 2 (Product): Enter Product Name, Brand, and 13-digit BSTI Barcode.\n"
                        + "   - Step 3 (Pricing / Violation): Choose PRICE_GOUGING, EXPIRED_GOODS, COUNTERFEIT_PRODUCT, WEIGHT_MEASUREMENT_FRAUD, or ADULTERATION, and enter Printed MRP vs Demanded Price.\n"
                        + "   - Step 4 (Evidence): Upload Cash Memo / Purchase Receipt and product label photo (mandatory under Section 60 within 30 days).\n"
                        + "   - Step 5 (Submit to DNCRP): Routed through Complaint Intake Officer -> Investigation Officer -> Adjudication Officer. Under Section 76(4) of the DNCRP Act 2009, the citizen receives 25% of the administrative fine collected.\n"
                        + "3. LIVE DATABASE RECORDS FOR " + subject + ":\n"
                        + "   - Active Consumer Complaints: " + json(context.getOrDefault("my_complaints", List.of())) + "\n"
                        + "   - Active Police Crime Reports: " + json(context.getOrDefault("my_reports", List.of())) + "\n"
                        + "   - Active Emergency Alerts: " + json(context.getOrDefault("active_alerts", List.of())) + "\n"
                        + "   - Matched Barcode Registry: " + json(context.get("matched_barcode")) + "\n"
                        + "   - Matched Shop Profile: " + json(context.get("matched_shop")) + "\n"
                        + "Keep your response clear, well-structured with bullet points, and if an interactive Action Card is attached below (like '1-Click Auto-Fill Police Crime Docket' or '1-Click Auto-Fill DNCRP Complaint Form'), tell the user they can click the button below to jump straight into the pre-filled form!";

        List<Map<String, Object>> contents = new ArrayList<>();
        for (Map<String, Object> turn : history) {
            Object text = turn.get("text");
            if (text != null && !text.toString().isBlank()) {
                String role = "user".equals(turn.get("sender")) ? "user" : "model";
                contents.add(Map.of("role", role,
                        "parts", List.of(Map.of("text", text.toString()))));
            }
            if (contents.size() >= 6) break;
        }
        contents.add(Map.of("role", "user",
                "parts", List.of(Map.of("text", message))));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("system_instruction",
                Map.of("parts", List.of(Map.of("text", prompt))));
        payload.put("contents", contents);
        payload.put("generationConfig",
                Map.of("temperature", 0.35, "maxOutputTokens", 2048));
        String body = json(payload);

        for (String key : keys) {
            for (String model : cascade()) {
                String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                        + model + ":generateContent?key=" + key;
                GeminiHttpResult result = geminiGateway.post(url, key, body);
                if (result.statusCode() == 200) {
                    String text = geminiText(result.body());
                    if (text != null && !text.isBlank()) return new GeminiReply(text, model);
                } else if (result.statusCode() == 429
                        || result.statusCode() == 500
                        || result.statusCode() == 503) {
                    try { Thread.sleep(250); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                }
            }
        }
        return null;
    }

    private List<String> cascade() {
        List<String> cascade = new ArrayList<>();
        cascade.add(configuredModel);
        for (String model : MODELS) {
            if (!model.equals(configuredModel) && cascade.size() < 4) cascade.add(model);
        }
        return cascade;
    }

    private String geminiText(String body) {
        if (body == null || body.isBlank()) return null;
        try {
            JsonNode candidates = JSON.readTree(body).path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) return null;
            JsonNode parts = candidates.get(0).path("content").path("parts");
            StringBuilder text = new StringBuilder();
            if (parts.isArray()) {
                for (JsonNode part : parts) {
                    if (part.hasNonNull("text")) text.append(part.get("text").asText());
                }
            }
            return text.toString().strip();
        } catch (Exception exception) {
            return null;
        }
    }

    private String generateLocalRag(
            User user,
            String message,
            Map<String, Object> context,
            List<Map<String, Object>> actions) {
        String lower = message.toLowerCase(Locale.ROOT);
        Set<String> types = actions.stream()
                .map(a -> String.valueOf(a.get("type")))
                .collect(Collectors.toSet());
        if (types.contains("EMERGENCY_SOS_CARD")) {
            return "**URGENT SAFETY PROTOCOL ACTIVATED**\n\n"
                    + "I detected an active emergency or threat in your message. Please use the **1-Click Emergency SOS Dispatch Card** below to transmit your GPS location to the nearest Police Command immediately, or call **999**.";
        }
        if (types.contains("BARCODE_VERIFICATION_CARD")) {
            Map<String, Object> action = actions.stream()
                    .filter(a -> "BARCODE_VERIFICATION_CARD".equals(a.get("type")))
                    .findFirst().orElseThrow();
            if (Boolean.TRUE.equals(action.get("found"))) {
                Map<String, Object> p = cast(action.get("product"));
                String status = "AUTHENTIC".equals(p.get("status"))
                        ? "✅ BSTI AUTHENTIC" : "⚠️ FLAGGED COUNTERFEIT";
                return "**BSTI Registry Lookup Complete for `" + p.get("barcode") + "`**\n\n"
                        + "- **Product**: " + p.get("productName") + " (" + p.get("companyName") + ")\\n"
                        + "- **BSTI Certification**: `" + p.get("bstiStandard") + "` — **" + status + "**\\n"
                        + "- **Official Government MRP**: **৳" + p.get("mrp") + "**\\n\\n"
                        + "If a merchant charged you more than **৳" + p.get("mrp")
                        + "** or sold a tampered batch, you can file a DNCRP complaint in 1 click.";
            }
            return "⚠️ **Barcode `" + action.get("barcode") + "` Not Found in BSTI Registry**\n\n"
                    + "This barcode is not registered in the verified BSTI product catalog. Exercise caution and keep your purchase cash memo if you suspect a counterfeit product under **Section 50 of the DNCRP Act 2009**.";
        }
        if (types.contains("CASE_STATUS_CARD")) {
            List<Map<String, Object>> cards = actions.stream()
                    .filter(a -> "CASE_STATUS_CARD".equals(a.get("type"))).toList();
            List<String> lines = new ArrayList<>();
            lines.add("Here is the live status of your **" + cards.size()
                    + " active docket(s)** from the SentinelX database:");
            for (Map<String, Object> card : cards) {
                lines.add("- **`" + card.get("trackingNumber") + "`** (" + card.get("title")
                        + "): Status **`" + card.get("status") + "`** in **`"
                        + card.get("workflowQueue") + "`** queue • Assigned to **"
                        + card.get("assignedOfficer") + "**");
            }
            lines.add("\nYou can click **Open Direct Officer Chat** on any card below to message the assigned authority directly.");
            return String.join("\n", lines);
        }
        if (types.contains("PREFILL_CRIME_REPORT")) {
            return "**How to File a Police Crime / GD Report on SentinelX (5-Step Guided Workflow)**\n\n"
                    + "- **Step 1 (Incident & Severity)**: Select the crime category (`THEFT_ROBBERY`, `FRAUD_SCAM`, `EXTORTION`, `ASSAULT`, `HARASSMENT`, `CYBER_CRIME`) and urgency level (`LOW` to `CRITICAL`).\n"
                    + "- **Step 2 (Thana Jurisdiction & Timestamp)**: Select your **Division, District, and Thana** so SentinelX automatically routes your docket to that Police Station's Intake Officer.\n"
                    + "- **Step 3 (Narrative & Anonymous Shield)**: Describe what happened and optionally toggle **Request Identity Confidentiality** to mask your identity.\n"
                    + "- **Step 4 (Evidence Upload)**: Attach photos, screenshots, or documents.\n"
                    + "- **Step 5 (Submit & Official GD Docket)**: Receive an official **`CR-DHA-2026-XXXX` GD Docket** with a live 2-way **Officer Inquiry Channel**.\n\n"
                    + "Click **1-Click Auto-Fill Police Crime Docket** below to open the Crime Report wizard right now!";
        }
        if (types.contains("REWARD_CALCULATOR_CARD")
                || types.contains("PREFILL_CONSUMER_COMPLAINT")) {
            Map<String, Object> reward = actions.stream()
                    .filter(a -> "REWARD_CALCULATOR_CARD".equals(a.get("type")))
                    .findFirst().orElse(null);
            if (reward != null) {
                long fine = Math.round(((Number) reward.get("estimatedFine")).doubleValue());
                long payout = Math.round(((Number) reward.get("statutoryReward25")).doubleValue());
                return "**DNCRP Legal Assessment & 25% Statutory Reward Calculation**\n\n"
                        + "- **Violation Identified**: Selling above printed MRP (**+৳"
                        + reward.get("overcharge") + " overcharge**) violates **Section 40 of the Consumer Rights Protection Act 2009**.\n"
                        + "- **Statutory Penalty**: Up to **৳50,000 administrative fine** (or up to 1 year imprisonment).\n"
                        + "- **Your 25% Citizen Reward (Section 76(4))**: Upon fine realization (est. ৳"
                        + String.format(Locale.US, "%,d", fine) + "), you are legally entitled to **৳"
                        + String.format(Locale.US, "%,d", payout) + "**.\n"
                        + "- **Mandatory Checklist**: File within **30 days** and attach a photo of the **Cash Memo / Receipt** and the **MRP label**.\n\n"
                        + "Click **1-Click Auto-Fill DNCRP Complaint Form** below to load all extracted details directly into the filing form!";
            }
            return "**How to File a DNCRP Consumer Dispute on SentinelX**\n\n"
                    + "- **Step 1–3**: Enter the **Shop Name**, **District/Thana**, **Product Name**, and **MRP vs Demanded Price**.\n"
                    + "- **Step 4 (Mandatory Evidence)**: Attach your **Cash Memo / Purchase Receipt** (required within 30 days under Section 60).\n"
                    + "- **3-Stage Authority Review**: Routed from **Complaint Intake Officer** $\\rightarrow$ **Investigation Officer** $\\rightarrow$ **Adjudication Officer**.\n"
                    + "- **25% Citizen Reward**: Under **Section 76(4) of the DNCRP Act 2009**, you receive **25% of the administrative fine** collected.\n\n"
                    + "Click the **1-Click Auto-Fill DNCRP Complaint Form** button below to open the pre-populated complaint form.";
        }
        if (any(lower, "reward", "25%", "section 76", "fine", "compensation", "পুরস্কার")) {
            return "**How the 25% DNCRP Citizen Reward Works (Section 76(4) of DNCRP Act 2009)**\n\n"
                    + "1. **File Within 30 Days**: Submit your complaint on SentinelX within 30 days of the purchase with a receipt/cash memo.\n"
                    + "2. **3-Stage Verification**:\n"
                    + "   - **Complaint Intake Officer**: Verifies your receipt and hands over to Investigation.\n"
                    + "   - **Investigation Officer**: Conducts a physical market/shop inspection and submits an Investigation Summary.\n"
                    + "   - **Adjudication Officer**: Conducts the hearing and imposes an administrative fine (e.g., ৳20,000–৳50,000).\n"
                    + "3. **Automatic 25% Disbursement**: Under **Section 76(4)**, **25% of the collected fine** is awarded directly to you and recorded on your official DNCRP Docket.";
        }
        return "Hello **" + value(user.getFullName(), "Citizen") + "**! I am your **SentinelX Dual-Engine Civic & Legal Copilot** "
                + "(currently tracking **" + castList(context.getOrDefault("my_reports", List.of())).size()
                + " Police GD(s)** and **" + castList(context.getOrDefault("my_complaints", List.of())).size()
                + " DNCRP Complaint(s)** in your account).\n\n"
                + "Ask me anything or click a quick action below:\n"
                + "- **File or Auto-Fill a Crime Report / GD**: Ask *\"How can I make a crime report?\"* or describe an incident (*\"My phone was stolen in Dhanmondi\"*).\n"
                + "- **File a DNCRP Consumer Dispute & 25% Reward**: Describe a shop overcharge (*\"Shop in Uttara charged 2450 BDT for 1850 BDT baby milk\"*).\n"
                + "- **Track Your Live Dockets & Chat with Officers**: Ask *\"Track my latest case\"* or paste any `CR-...` / `DNCRP-...` ID.";
    }

    private List<String> suggestions(String message, List<Map<String, Object>> actions) {
        Set<String> types = actions.stream()
                .map(a -> String.valueOf(a.get("type")))
                .collect(Collectors.toSet());
        if (types.contains("PREFILL_CONSUMER_COMPLAINT")) {
            return List.of("How does the 25% DNCRP reward work?",
                    "Verify barcode 8901030491024", "Track my latest case");
        }
        if (types.contains("CASE_STATUS_CARD")) {
            return List.of("Shop in Uttara charged 2450 BDT for 1850 BDT baby milk",
                    "Verify barcode 8901030491024",
                    "How does the 25% DNCRP reward work?");
        }
        return List.of("Track my latest case",
                "Shop in Uttara charged 2450 BDT for 1850 BDT baby milk",
                "Verify barcode 8901030491024",
                "How does the 25% DNCRP reward work?");
    }

    private Map<String, Object> crimeContext(CrimeReport r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("caseId", r.getCaseId());
        m.put("title", r.getTitle());
        m.put("status", r.getStatus());
        m.put("workflowQueue", r.getWorkflowQueue());
        m.put("assignedOfficerName", r.getAssignedOfficerName());
        m.put("assignedStation", r.getAssignedOfficerStation());
        return m;
    }

    private Map<String, Object> complaintContext(ConsumerComplaint c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("trackingNumber", c.getTrackingNumber());
        m.put("shopName", c.getShopName());
        m.put("productName", c.getProductName());
        m.put("status", c.getStatus());
        m.put("workflowQueue", c.getWorkflowQueue());
        m.put("assignedOfficerName", c.getAssignedOfficerName());
        m.put("timeline", jsonArray(c.getTimeline()));
        return m;
    }

    private Map<String, Object> alertContext(EmergencyAlert a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("alertCode", a.getAlertCode());
        m.put("emergencyType", a.getEmergencyType());
        m.put("title", a.getTitle());
        m.put("message", a.getMessage());
        m.put("affectedArea", a.getAffectedArea());
        m.put("district", a.getDistrict());
        m.put("latitude", a.getLatitude());
        m.put("longitude", a.getLongitude());
        m.put("severity", a.getSeverity());
        m.put("isActive", a.getIsActive());
        m.put("expirationTime", a.getExpirationTime());
        m.put("createdAt", a.getCreatedAt());
        return m;
    }

    private Map<String, Object> barcodeContext(BarcodeVerification p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("barcode", p.getBarcode());
        m.put("productName", p.getProductName());
        m.put("companyName", p.getCompanyName());
        m.put("bstiStandard", p.getBstiStandard());
        m.put("mrp", p.getMrp());
        m.put("isRegistered", p.getIsRegistered());
        m.put("status", p.getStatus());
        return m;
    }

    private Map<String, Object> shopContext(ShopReputation s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.getId());
        m.put("shopName", s.getShopName());
        m.put("tradeLicenseOrBIN", s.getTradeLicenseOrBIN());
        m.put("address", s.getAddress());
        m.put("district", s.getDistrict());
        m.put("thana", s.getThana());
        m.put("category", s.getCategory());
        m.put("trustScore", s.getTrustScore());
        m.put("totalComplaints", s.getTotalComplaints());
        m.put("resolvedComplaints", s.getResolvedComplaints());
        m.put("complianceStatus", s.getComplianceStatus());
        return m;
    }

    private String latestNote(Map<String, Object> context, String fallback) {
        Object timeline = context.get("timeline");
        if (timeline instanceof List<?> entries && !entries.isEmpty()) {
            Object last = entries.get(entries.size() - 1);
            if (last instanceof Map<?, ?> entry) {
                Object note = entry.get("note");
                if (note != null && !note.toString().isBlank()) return note.toString();
            }
        }
        return fallback;
    }

    private List<?> jsonArray(JsonNode node) {
        if (node == null || !node.isArray()) return List.of();
        List<Object> result = new ArrayList<>();
        for (JsonNode item : node) {
            try { result.add(JSON.treeToValue(item, Object.class)); }
            catch (Exception ignored) {}
        }
        return result;
    }

    private String[] detectJurisdiction(String lower) {
        for (Map.Entry<String, String[]> entry : THANAS.entrySet()) {
            if (lower.contains(entry.getKey())) {
                return new String[]{entry.getValue()[0], entry.getValue()[1]};
            }
        }
        String selectedThana = "";
        double[] selectedCoordinates = null;
        for (Map.Entry<String, double[]> entry : GEO_THANAS.entrySet()) {
            String name = entry.getKey();
            if (name.length() >= 4 && lower.contains(name)
                    && name.length() > selectedThana.length()) {
                selectedThana = name;
                selectedCoordinates = entry.getValue();
            }
        }
        if (selectedCoordinates != null) {
            String district = "";
            double min = Double.POSITIVE_INFINITY;
            for (Map.Entry<String, double[]> entry : GEO_DISTRICTS.entrySet()) {
                double[] coordinates = entry.getValue();
                double distance = haversine(
                        selectedCoordinates[0], selectedCoordinates[1],
                        coordinates[0], coordinates[1]);
                if (distance < min) {
                    min = distance;
                    district = entry.getKey();
                }
            }
            return new String[]{titleCase(district), titleCase(selectedThana)};
        }
        return new String[]{"", ""};
    }

    private static boolean any(String message, String... words) {
        for (String word : words) {
            if (message.contains(word.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static Object value(Object value, Object fallback) {
        return value == null || value.toString().isBlank() ? fallback : value;
    }

    private static String firstNonBlank(Object... values) {
        for (Object value : values) {
            if (value != null && !value.toString().isBlank()) return value.toString();
        }
        return "";
    }

    private static String roleSubject(User user) {
        String name = value(user.getFullName(), "Citizen").toString();
        String role = value(user.getRole(), "CITIZEN").toString();
        if ("CITIZEN".equals(role)) return "citizen " + name;
        return role.toLowerCase(Locale.ROOT).replace('_', ' ') + " " + name;
    }

    private static String titleCase(String value) {
        if (value == null || value.isBlank()) return "";
        String[] parts = value.toLowerCase(Locale.ROOT).split("\\s+");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private static double haversine(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static Map<String, double[]> loadGeo(String section) {
        Map<String, double[]> result = new LinkedHashMap<>();
        try (InputStream stream = ChatbotService.class.getResourceAsStream(
                "/bd/sentinelx/service/bangladesh-geo-data.json")) {
            if (stream == null) return result;
            JsonNode root = JSON.readTree(stream).path(section);
            var fields = root.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                JsonNode coordinates = field.getValue();
                if (coordinates.isArray() && coordinates.size() >= 2) {
                    result.put(field.getKey(),
                            new double[]{coordinates.get(0).asDouble(),
                                    coordinates.get(1).asDouble()});
                }
            }
        } catch (Exception ignored) {}
        return result;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String json(Object value) {
        try { return JSON.writeValueAsString(value); }
        catch (Exception exception) { return "null"; }
    }

    private static Map<String, Object> response(
            String reply,
            String engine,
            List<Map<String, Object>> actions,
            List<String> suggestions) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("reply", reply);
        response.put("engine", engine);
        response.put("actions", actions);
        response.put("suggestions", suggestions);
        return response;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Object value) {
        return value instanceof Map<?, ?> map
                ? (Map<String, Object>) map
                : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castList(Object value) {
        if (!(value instanceof List<?> list)) return List.of();
        return (List<Map<String, Object>>) list;
    }

    public record GeminiReply(String text, String model) {}
    public record GeminiHttpResult(int statusCode, String body) {}

    public interface GeminiHttpGateway {
        GeminiHttpResult post(String url, String apiKey, String body);
    }

    @Component
    public static class RestGeminiHttpGateway implements GeminiHttpGateway {
        private final RestClient restClient;

        public RestGeminiHttpGateway(RestClient.Builder builder) {
            JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory();
            factory.setReadTimeout(Duration.ofSeconds(9));
            this.restClient = builder.requestFactory(factory).build();
        }

        @Override
        public GeminiHttpResult post(String url, String apiKey, String body) {
            try {
                return restClient.post()
                        .uri(url)
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", apiKey)
                        .body(body)
                        .exchange((request, response) -> new GeminiHttpResult(
                                response.getStatusCode().value(),
                                new String(response.getBody().readAllBytes(),
                                        StandardCharsets.UTF_8)));
            } catch (Exception exception) {
                return new GeminiHttpResult(0, null);
            }
        }
    }
}
