package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.BarcodeVerification;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.BarcodeVerificationRepository;
import bd.sentinelx.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ConsumerRegistryControllerTest {

    private AuthContext authContext;
    private BarcodeVerificationRepository barcodeRepository;
    private AuditService auditService;
    private HttpServletRequest request;
    private User currentUser;
    private ConsumerRegistryController controller;

    @BeforeEach
    void setUp() {
        authContext = mock(AuthContext.class);
        barcodeRepository = mock(BarcodeVerificationRepository.class);
        auditService = mock(AuditService.class);
        request = mock(HttpServletRequest.class);
        currentUser = new User();
        currentUser.setId("consumer-officer-1");
        currentUser.setFullName("Officer");
        currentUser.setRole("CONSUMER_RIGHTS");
        when(authContext.requireRoles(any(String[].class))).thenReturn(currentUser);
        when(barcodeRepository.save(any(BarcodeVerification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        controller = new ConsumerRegistryController(authContext, barcodeRepository, auditService, request);
    }

    @Test
    void listsRegistryProductsForAuthorizedConsumerStaff() {
        BarcodeVerification product = new BarcodeVerification();
        when(barcodeRepository.findAll()).thenReturn(List.of(product));

        assertEquals(List.of(product), controller.getBarcodes().get("barcodes"));
    }

    @Test
    void requiresBarcodeProductAndCompanyFields() {
        var response = controller.registerBarcode(Map.of("barcode", "8941100349281"));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verify(barcodeRepository, never()).save(any(BarcodeVerification.class));
    }

    @Test
    void savesCounterfeitFlagAndAuditsTheRegistration() {
        Map<String, Object> input = Map.of(
                "barcode", "8941100349281",
                "productName", "Sample product",
                "companyName", "Sample company",
                "mrp", 55.5,
                "status", "COUNTERFEIT_FLAGGED");

        var response = controller.registerBarcode(input);
        BarcodeVerification product = (BarcodeVerification) response.getBody().get("product");

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(false, product.getIsRegistered());
        assertEquals("COUNTERFEIT_FLAGGED", product.getStatus());
        assertEquals(55.5, product.getMrp());
        verify(auditService).log(
                "consumer-officer-1",
                "Officer",
                "CONSUMER_RIGHTS",
                "UPDATE_BARCODE_REGISTRY",
                "8941100349281",
                "Product barcode [8941100349281] registered with status [COUNTERFEIT_FLAGGED].",
                "SUCCESS",
                null,
                "127.0.0.1");
    }
}
