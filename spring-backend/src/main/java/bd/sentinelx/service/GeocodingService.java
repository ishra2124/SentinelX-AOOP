package bd.sentinelx.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class GeocodingService {

    public record Coordinates(double latitude, double longitude) {
    }

    private static final Coordinates DHAKA_DEFAULT = new Coordinates(23.8103, 90.4125);
    private static final Map<String, Coordinates> LOCAL_HOTSPOTS = hotspots();
    private static final Map<String, Coordinates> DISTRICT_QUALIFIED_THANAS = qualifiedThanas();
    private static final Pattern DISTRICT_SUFFIX =
            Pattern.compile("(?i)\\s*(district|division|zila)\\b");
    private static final Pattern THANA_SUFFIX =
            Pattern.compile("(?i)\\s*(thana|upazila|ps|police\\s*station|sadar)\\b");

    public Coordinates resolveCoordinates(
            String locationName,
            String thana,
            String district,
            Double latitude,
            Double longitude) {
        String cleanLocation = lowerTrim(locationName);
        String cleanThana = lowerTrim(thana);
        String cleanDistrict = lowerTrim(district);

        for (Map.Entry<String, Coordinates> hotspot : LOCAL_HOTSPOTS.entrySet()) {
            String name = hotspot.getKey();
            if (name.contains(cleanLocation) && !cleanLocation.isEmpty()) {
                return hotspot.getValue();
            }
            if (name.contains(cleanThana) && !cleanThana.isEmpty()) {
                return hotspot.getValue();
            }
            if (cleanLocation.contains(name) || cleanThana.contains(name)) {
                return hotspot.getValue();
            }
        }

        if (latitude != null && longitude != null) {
            boolean bogusDhakaDefault = Math.abs(latitude - DHAKA_DEFAULT.latitude()) < 0.001
                    && Math.abs(longitude - DHAKA_DEFAULT.longitude()) < 0.001
                    && !cleanDistrict.isEmpty()
                    && !cleanDistrict.contains("dhaka");
            if (!bogusDhakaDefault && latitude != 0.0 && longitude != 0.0) {
                return new Coordinates(latitude, longitude);
            }
        }

        String pureDistrict = DISTRICT_SUFFIX.matcher(cleanDistrict).replaceAll("").trim();
        String pureThana = cleanThana.isEmpty()
                ? ""
                : THANA_SUFFIX.matcher(cleanThana).replaceAll("").trim();

        if (!pureDistrict.isEmpty() && !pureThana.isEmpty()) {
            Coordinates qualified = DISTRICT_QUALIFIED_THANAS.get(pureDistrict + ":" + pureThana);
            if (qualified != null) {
                return qualified;
            }
        }

        Map<String, Coordinates> thanas = BangladeshGeoData.thanas();
        Coordinates directThana = thanas.get(cleanThana);
        if (directThana != null) {
            return directThana;
        }
        directThana = thanas.get(pureThana);
        if (directThana != null) {
            return directThana;
        }

        if (!cleanThana.isEmpty()) {
            for (Map.Entry<String, Coordinates> entry : thanas.entrySet()) {
                String thanaName = entry.getKey();
                if (!pureThana.isEmpty()
                        && (pureThana.equals(thanaName)
                        || pureThana.contains(thanaName)
                        || thanaName.contains(pureThana))) {
                    return entry.getValue();
                }
                if (cleanThana.contains(thanaName)) {
                    return entry.getValue();
                }
            }
        }

        if (!cleanLocation.isEmpty()) {
            Coordinates locationThana = thanas.get(cleanLocation);
            if (locationThana != null) {
                return locationThana;
            }
            for (Map.Entry<String, Coordinates> entry : thanas.entrySet()) {
                if (entry.getKey().length() >= 4 && cleanLocation.contains(entry.getKey())) {
                    return entry.getValue();
                }
            }
        }

        Map<String, Coordinates> districts = BangladeshGeoData.districts();
        Coordinates directDistrict = districts.get(cleanDistrict);
        if (directDistrict != null) {
            return directDistrict;
        }
        directDistrict = districts.get(pureDistrict);
        if (directDistrict != null) {
            return directDistrict;
        }

        if (!cleanDistrict.isEmpty()) {
            for (Map.Entry<String, Coordinates> entry : districts.entrySet()) {
                String districtName = entry.getKey();
                if (!pureDistrict.isEmpty()
                        && (pureDistrict.equals(districtName)
                        || pureDistrict.contains(districtName)
                        || districtName.contains(pureDistrict))) {
                    return entry.getValue();
                }
                if (cleanDistrict.contains(districtName)) {
                    return entry.getValue();
                }
            }
        }

        return DHAKA_DEFAULT;
    }

    private static String lowerTrim(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static Map<String, Coordinates> hotspots() {
        Map<String, Coordinates> hotspots = new LinkedHashMap<>();
        hotspots.put("assim", new Coordinates(24.5828, 90.2655));
        hotspots.put("assim bazar", new Coordinates(24.5828, 90.2655));
        hotspots.put("fulbaria bus stand", new Coordinates(24.6358, 90.2673));
        hotspots.put("fulbaria", new Coordinates(24.6333, 90.2667));
        hotspots.put("khalishpur super market", new Coordinates(22.8589, 89.5398));
        hotspots.put("baridhara dohs", new Coordinates(23.8050, 90.4150));
        hotspots.put("gulshan 1", new Coordinates(23.7780, 90.4170));
        hotspots.put("gulshan 2", new Coordinates(23.7925, 90.4078));
        hotspots.put("dhanmondi 27", new Coordinates(23.7538, 90.3756));
        hotspots.put("dhanmondi 32", new Coordinates(23.7510, 90.3780));
        hotspots.put("shahbagh", new Coordinates(23.7380, 90.3950));
        hotspots.put("tsc du", new Coordinates(23.7320, 90.3950));
        return Collections.unmodifiableMap(hotspots);
    }

    private static Map<String, Coordinates> qualifiedThanas() {
        Map<String, Coordinates> locations = new LinkedHashMap<>();
        locations.put("sylhet:kotwali", new Coordinates(24.8949, 91.8687));
        locations.put("chattogram:kotwali", new Coordinates(22.3350, 91.8325));
        locations.put("dhaka:kotwali", new Coordinates(23.7125, 90.4050));
        locations.put("rangpur:kotwali", new Coordinates(25.7500, 89.2500));
        locations.put("barishal:kotwali", new Coordinates(22.7010, 90.3535));
        locations.put("mymensingh:kotwali", new Coordinates(24.7550, 90.4050));
        locations.put("mymensingh:fulbaria", new Coordinates(24.6358, 90.2673));
        locations.put("dinajpur:fulbari", new Coordinates(25.5167, 88.8833));
        locations.put("kurigram:fulbari", new Coordinates(25.9500, 89.5667));
        locations.put("thakurgaon:pirganj", new Coordinates(25.8500, 88.3667));
        locations.put("rangpur:pirganj", new Coordinates(25.4167, 89.3167));
        locations.put("bogura:shibganj", new Coordinates(24.9833, 89.3167));
        locations.put("chapainawabganj:shibganj", new Coordinates(24.6833, 88.1667));
        locations.put("bogura:sherpur", new Coordinates(24.6667, 89.4167));
        locations.put("sherpur:sherpur sadar", new Coordinates(25.0167, 90.0167));
        locations.put("gazipur:kaliganj", new Coordinates(23.9167, 90.5667));
        locations.put("jhenaidah:kaliganj", new Coordinates(23.4167, 89.1333));
        locations.put("satkhira:kaliganj", new Coordinates(22.4500, 89.0333));
        locations.put("lalmonirhat:kaliganj", new Coordinates(25.9667, 89.2167));
        locations.put("kushtia:mirpur", new Coordinates(23.9333, 88.9833));
        locations.put("dhaka:mirpur", new Coordinates(23.8069, 90.3687));
        locations.put("dhaka:nawabganj", new Coordinates(23.6667, 90.1667));
        locations.put("dinajpur:nawabganj", new Coordinates(25.4167, 89.0833));
        return Collections.unmodifiableMap(locations);
    }
}
