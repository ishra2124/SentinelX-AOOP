package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.BarcodeVerification;
import bd.sentinelx.persistence.repository.BarcodeVerificationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BarcodeLookupServiceTest {

    private BarcodeVerificationRepository repository;
    private OpenFoodFactsClient openFoodFactsClient;
    private BarcodeLookupService service;

    @BeforeEach
    void setUp() {
        repository = mock(BarcodeVerificationRepository.class);
        openFoodFactsClient = mock(OpenFoodFactsClient.class);
        when(repository.save(any(BarcodeVerification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        service = new BarcodeLookupService(repository, openFoodFactsClient);
    }

    @Test
    void returnsProductsFromTheLocalRegistryBeforeExternalLookup() {
        BarcodeVerification product = product("8941100349281");
        when(repository.findById(product.getBarcode())).thenReturn(Optional.of(product));

        Map<String, Object> response = service.lookup(" 8941100349281 ");

        assertEquals("BSTI_NATIONAL_REGISTRY", response.get("source"));
        assertTrue((Boolean) response.get("found"));
        assertEquals(product, response.get("product"));
        verify(openFoodFactsClient, org.mockito.Mockito.never()).lookup(product.getBarcode());
    }

    @Test
    void appliesGs1BangladeshPrefixAndPersistsTheDiscoveredProduct() {
        when(repository.findById("8941100349281")).thenReturn(Optional.empty());
        when(openFoodFactsClient.lookup("8941100349281")).thenReturn(null);

        Map<String, Object> response = service.lookup("8941100349281");
        BarcodeVerification discovered = (BarcodeVerification) response.get("product");

        assertEquals("LIVE_WEB_EAN_REGISTRY", response.get("source"));
        assertEquals("PRAN / City Group Consumer Product [GTIN-9281]", discovered.getProductName());
        assertEquals("PRAN-RFL / City Group Bangladesh", discovered.getCompanyName());
        assertEquals(85.0, discovered.getMrp());
        assertTrue(discovered.getIsRegistered());
        verify(repository).save(discovered);
    }

    @Test
    void usesOpenFoodFactsProductDetailsWhenAvailable() throws Exception {
        String barcode = "12345678";
        when(repository.findById(barcode)).thenReturn(Optional.empty());
        when(openFoodFactsClient.lookup(barcode)).thenReturn(new ObjectMapper().readTree("""
                {"status":1,"product":{"product_name_en":"Rice","quantity":"1 kg","brands":"Brand A, Brand B"}}
                """));

        Map<String, Object> response = service.lookup(barcode);
        BarcodeVerification product = (BarcodeVerification) response.get("product");

        assertEquals("LIVE_WEB_EAN_REGISTRY", response.get("source"));
        assertEquals("Rice (1 kg)", product.getProductName());
        assertEquals("Brand A", product.getCompanyName());
        assertEquals("BDS 1769 / GS1 International Verified (Web Lookup)", product.getBstiStandard());
    }

    @Test
    void flagsSuspiciousBatchBeforeApplyingACompanyPrefix() {
        String barcode = "89411009999";
        when(repository.findById(barcode)).thenReturn(Optional.empty());
        when(openFoodFactsClient.lookup(barcode)).thenReturn(null);

        Map<String, Object> response = service.lookup(barcode);
        BarcodeVerification flagged = (BarcodeVerification) response.get("product");

        assertEquals("GS1_SURVEILLANCE_FILTER", response.get("source"));
        assertEquals("COUNTERFEIT_FLAGGED", flagged.getStatus());
        assertFalse(flagged.getIsRegistered());
        assertEquals(0.0, flagged.getMrp());
    }

    @Test
    void unknownBarcodeReturnsNotFoundWithoutPersisting() {
        String barcode = "123456789012";
        when(repository.findById(barcode)).thenReturn(Optional.empty());
        when(openFoodFactsClient.lookup(barcode)).thenReturn(null);

        Map<String, Object> response = service.lookup(barcode);

        assertEquals(false, response.get("found"));
        assertEquals(barcode, response.get("barcode"));
        verify(repository, org.mockito.Mockito.never()).save(any(BarcodeVerification.class));
    }

    private static BarcodeVerification product(String barcode) {
        BarcodeVerification product = new BarcodeVerification();
        product.setBarcode(barcode);
        product.setProductName("Local product");
        product.setCompanyName("Local company");
        product.setBstiStandard("BDS");
        product.setMrp(100.0);
        product.setIsRegistered(true);
        product.setStatus("AUTHENTIC");
        return product;
    }
}
