package bd.sentinelx.service;

import bd.sentinelx.persistence.model.ModelNormalizers;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class MockNidVerificationService implements NidVerificationService {

    private static final Map<String, Map<String, String>> PREDEFINED_REGISTRY = Map.of(
            "19922692015000123", Map.of(
                    "fullNameEn", "Tanvir Hossain", "fullNameBn", "তানভীর হোসেন", "dob", "1992-05-14",
                    "fatherName", "Md. Delowar Hossain", "motherName", "Suraiya Begum",
                    "address", "House 42, Road 11, Sector 4, Uttara, Dhaka", "district", "Dhaka",
                    "thana", "Uttara", "bloodGroup", "A+"),
            "5508192841", Map.of(
                    "fullNameEn", "Farhana Sultana", "fullNameBn", "ফারহানা সুলতানা", "dob", "1996-11-20",
                    "fatherName", "Khandakar Mofizur Rahman", "motherName", "Salma Khatun",
                    "address", "Holding 89, GEC Circle, Nasirabad, Chattogram", "district", "Chattogram",
                    "thana", "Panchlaish", "bloodGroup", "O+"),
            "8201948291", Map.of(
                    "fullNameEn", "Mahfuzur Rahman", "fullNameBn", "মাহফুজুর রহমান", "dob", "1988-03-09",
                    "fatherName", "Late Shamsul Haque", "motherName", "Hosne Ara Begum",
                    "address", "22/A, VIP Road, Kazir Dewri, Chattogram", "district", "Chattogram",
                    "thana", "Kotwali", "bloodGroup", "B+"),
            "9918237192", Map.of(
                    "fullNameEn", "Sadia Jahan", "fullNameBn", "সাদিয়া জাহান", "dob", "1998-08-25",
                    "fatherName", "Md. Shahidul Islam", "motherName", "Nasreen Akhtar",
                    "address", "Block C, Road 3, Mirpur-2, Dhaka", "district", "Dhaka",
                    "thana", "Mirpur", "bloodGroup", "AB+"));

    private static final List<String> DISTRICTS = List.of(
            "Dhaka", "Chattogram", "Sylhet", "Rajshahi", "Khulna", "Barishal", "Rangpur", "Mymensingh");
    private static final Map<String, List<String>> THANAS = Map.of(
            "Dhaka", List.of("Gulshan", "Dhanmondi", "Mirpur", "Uttara", "Motijheel", "Mohammadpur", "Tejgaon", "Banani"),
            "Chattogram", List.of("Kotwali", "Panchlaish", "Agrabad", "Khulshi", "Pahartali", "Halishahar"),
            "Sylhet", List.of("Kotwali", "Zindabazar", "Amberkhana", "Shahporan"),
            "Rajshahi", List.of("Boalia", "Motihar", "Rajpara"),
            "Khulna", List.of("Khulna Sadar", "Khalishpur", "Sonadanga", "Daulatpur"),
            "Barishal", List.of("Kotwali", "Airport", "Kawnia"),
            "Rangpur", List.of("Kotwali", "Tajhat"),
            "Mymensingh", List.of("Fulbaria", "Kotwali", "Muktagacha", "Trishal", "Bhaluka", "Gafargaon"));
    private static final List<String> NAMES_EN = List.of(
            "Kamrul Hassan", "Nusrat Jahan", "Shahadat Hossain", "Ariful Islam", "Tasnim Ahmed", "Sabrina Chowdhury");
    private static final List<String> NAMES_BN = List.of(
            "কামরুল হাসান", "নুসরাত জাহান", "শাহাদাত হোসেন", "আরিফুল ইসলাম", "তাসনিম আহমেদ", "সাবরিনা চৌধুরী");
    private static final List<String> BLOOD_GROUPS = List.of("A+", "B+", "O+", "AB+");

    @Override
    public Map<String, Object> verifyNid(String nidNumber, String dateOfBirth) {
        try {
            Thread.sleep(300);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        String cleanNid = (nidNumber == null ? "" : nidNumber.trim()).replaceAll("\\s+", "");
        if (!cleanNid.matches("^(\\d{10}|\\d{13}|\\d{17})$")) {
            throw new IllegalArgumentException(
                    "Invalid Bangladesh National ID format. NID must be 10 digits (Smart Card), 13 digits, or 17 digits.");
        }
        if (dateOfBirth == null || dateOfBirth.isBlank()) {
            throw new IllegalArgumentException("Date of Birth is required for biometric/NID cross-verification.");
        }

        Map<String, String> knownCitizen = PREDEFINED_REGISTRY.get(cleanNid);
        if (knownCitizen != null) {
            return result(cleanNid, knownCitizen.get("fullNameEn"), knownCitizen.get("fullNameBn"),
                    knownCitizen.get("dob"), knownCitizen.get("fatherName"), knownCitizen.get("motherName"),
                    knownCitizen.get("address"), knownCitizen.get("district"), knownCitizen.get("thana"),
                    knownCitizen.get("bloodGroup"));
        }

        int digitSum = cleanNid.chars().map(Character::getNumericValue).sum();
        String district = DISTRICTS.get(digitSum % DISTRICTS.size());
        List<String> thanas = THANAS.getOrDefault(district, List.of("Sadar"));
        String thana = thanas.get(digitSum % thanas.size());
        return result(
                cleanNid,
                NAMES_EN.get(digitSum % NAMES_EN.size()),
                NAMES_BN.get(digitSum % NAMES_BN.size()),
                dateOfBirth,
                "Md. Anisur Rahman",
                "Fatema Khatun",
                "House " + ((digitSum % 50) + 1) + ", Road " + ((digitSum % 20) + 1) + ", " + thana + ", " + district,
                district,
                thana,
                BLOOD_GROUPS.get(digitSum % BLOOD_GROUPS.size()));
    }

    private static Map<String, Object> result(
            String nid, String englishName, String bengaliName, String dob, String father, String mother,
            String address, String district, String thana, String bloodGroup) {
        return Map.ofEntries(
                Map.entry("verified", true),
                Map.entry("nidNumber", nid),
                Map.entry("fullNameEn", englishName),
                Map.entry("fullNameBn", bengaliName),
                Map.entry("dob", dob),
                Map.entry("fatherName", father),
                Map.entry("motherName", mother),
                Map.entry("address", address),
                Map.entry("district", district),
                Map.entry("thana", thana),
                Map.entry("bloodGroup", bloodGroup),
                Map.entry("verificationSource", "MOCK_VERIFICATION"),
                Map.entry("verifiedAt", ModelNormalizers.utcNowIso()));
    }
}
