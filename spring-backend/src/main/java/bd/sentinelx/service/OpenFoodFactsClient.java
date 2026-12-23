package bd.sentinelx.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class OpenFoodFactsClient {

    private static final Logger LOGGER = Logger.getLogger(OpenFoodFactsClient.class.getName());
    private static final String USER_AGENT = "SentinelX-Bangladesh-DNCRP/1.0";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public OpenFoodFactsClient(ObjectMapper objectMapper) {
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        this.objectMapper = objectMapper;
    }

    public JsonNode lookup(String barcode) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://world.openfoodfacts.org/api/v2/product/" + barcode + ".json"))
                .timeout(Duration.ofSeconds(4))
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                LOGGER.warning("OpenFoodFacts returned HTTP " + response.statusCode() + " for barcode lookup.");
                return null;
            }
            return objectMapper.readTree(response.body());
        } catch (IOException exception) {
            LOGGER.log(Level.WARNING, "OpenFoodFacts barcode lookup failed.", exception);
            return null;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOGGER.log(Level.WARNING, "OpenFoodFacts barcode lookup was interrupted.", exception);
            return null;
        }
    }
}
