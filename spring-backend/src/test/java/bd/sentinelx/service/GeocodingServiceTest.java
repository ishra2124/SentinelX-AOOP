package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GeocodingServiceTest {

    private final GeocodingService service = new GeocodingService();

    @Test
    void hotspotOverridesProvidedCoordinates() {
        assertEquals(
                new GeocodingService.Coordinates(24.5828, 90.2655),
                service.resolveCoordinates("Assim Bazar", null, "Mymensingh", 23.0, 90.0));
    }

    @Test
    void validCoordinateOverrideIsPreserved() {
        assertEquals(
                new GeocodingService.Coordinates(22.15, 91.05),
                service.resolveCoordinates(null, null, "Chattogram", 22.15, 91.05));
    }

    @Test
    void bogusDhakaDefaultIsReplacedByNonDhakaDistrictCenter() {
        assertEquals(
                new GeocodingService.Coordinates(22.3569, 91.7832),
                service.resolveCoordinates(null, null, "Chattogram", 23.8103, 90.4125));
    }

    @Test
    void districtQualifiedAmbiguousThanaUsesItsDistrictCoordinates() {
        assertEquals(
                new GeocodingService.Coordinates(24.8949, 91.8687),
                service.resolveCoordinates(null, "Kotwali", "Sylhet", null, null));
        assertEquals(
                new GeocodingService.Coordinates(22.335, 91.8325),
                service.resolveCoordinates(null, "Kotwali", "Chattogram", null, null));
    }

    @Test
    void thanaLookupAndDistrictFallbackUseCompleteDataset() {
        assertEquals(
                new GeocodingService.Coordinates(23.8759, 90.3795),
                service.resolveCoordinates(null, "Uttara", "Dhaka", null, null));
        assertEquals(
                new GeocodingService.Coordinates(26.3411, 88.5542),
                service.resolveCoordinates(null, null, "Panchagarh District", null, null));
        assertEquals(73, BangladeshGeoData.districts().size());
        assertEquals(672, BangladeshGeoData.thanas().size());
    }
}
