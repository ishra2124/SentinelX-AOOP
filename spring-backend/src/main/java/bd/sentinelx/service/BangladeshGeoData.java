package bd.sentinelx.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

final class BangladeshGeoData {

    private static final String RESOURCE = "/bd/sentinelx/service/bangladesh-geo-data.json";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, GeocodingService.Coordinates> DISTRICTS = loadCoordinates("districts");
    private static final Map<String, GeocodingService.Coordinates> THANAS = loadCoordinates("thanas");

    private BangladeshGeoData() {
    }

    static Map<String, GeocodingService.Coordinates> districts() {
        return DISTRICTS;
    }

    static Map<String, GeocodingService.Coordinates> thanas() {
        return THANAS;
    }

    private static Map<String, GeocodingService.Coordinates> loadCoordinates(String section) {
        try (InputStream input = BangladeshGeoData.class.getResourceAsStream(RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing geographic dataset resource: " + RESOURCE);
            }
            JsonNode entries = JSON.readTree(input).path(section);
            Map<String, GeocodingService.Coordinates> coordinates = new LinkedHashMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = entries.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                JsonNode point = entry.getValue();
                coordinates.put(
                        entry.getKey(),
                        new GeocodingService.Coordinates(point.get(0).asDouble(), point.get(1).asDouble()));
            }
            return Collections.unmodifiableMap(coordinates);
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
