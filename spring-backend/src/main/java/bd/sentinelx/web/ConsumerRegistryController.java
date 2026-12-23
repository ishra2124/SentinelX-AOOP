package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.BarcodeVerification;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.BarcodeVerificationRepository;
import bd.sentinelx.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/consumer")
public class ConsumerRegistryController {

    private static final String[] ALLOWED_ROLES = {"CONSUMER_RIGHTS", "ADMIN"};

    private final AuthContext authContext;
    private final BarcodeVerificationRepository barcodeRepository;
    private final AuditService auditService;
    private final HttpServletRequest request;

    public ConsumerRegistryController(
            AuthContext authContext,
            BarcodeVerificationRepository barcodeRepository,
            AuditService auditService,
            HttpServletRequest request) {
        this.authContext = authContext;
        this.barcodeRepository = barcodeRepository;
        this.auditService = auditService;
        this.request = request;
    }

    @GetMapping("/barcodes")
    public Map<String, Object> getBarcodes() {
        authContext.requireRoles(ALLOWED_ROLES);
        List<BarcodeVerification> barcodes = barcodeRepository.findAll();
        return Map.of("success", true, "barcodes", barcodes);
    }

    @PostMapping("/barcodes")
    public ResponseEntity<Map<String, Object>> registerBarcode(
            @RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> data = body == null ? Map.of() : body;
        String barcode = stringValue(data.get("barcode"));
        String productName = stringValue(data.get("productName"));
        String companyName = stringValue(data.get("companyName"));
        if (isFalsy(barcode) || isFalsy(productName) || isFalsy(companyName)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Barcode, Product Name, and Company are required."));
        }

        String standard = data.containsKey("bstiStandard")
                ? stringValue(data.get("bstiStandard"))
                : "BSTI Standard BDS 2026";
        String status = data.containsKey("status") ? stringValue(data.get("status")) : "AUTHENTIC";
        double mrp = data.containsKey("mrp") ? Double.parseDouble(data.get("mrp").toString()) : 100.0;
        BarcodeVerification product = new BarcodeVerification();
        product.setBarcode(barcode.trim());
        product.setProductName(productName.trim());
        product.setCompanyName(companyName.trim());
        product.setBstiStandard(standard);
        product.setMrp(mrp);
        product.setIsRegistered(!"COUNTERFEIT_FLAGGED".equals(status));
        product.setStatus(status);
        product = barcodeRepository.save(product);

        auditService.log(
                user.getId(),
                user.getFullName(),
                user.getRole(),
                "UPDATE_BARCODE_REGISTRY",
                barcode,
                "Product barcode [" + barcode + "] registered with status [" + status + "].",
                "SUCCESS",
                null,
                request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "product", product));
    }

    private static String stringValue(Object value) {
        return value == null ? null : value.toString();
    }

    private static boolean isFalsy(Object value) {
        if (value == null) return true;
        if (value instanceof Boolean bool) return !bool;
        if (value instanceof Number number) return number.doubleValue() == 0.0;
        if (value instanceof String string) return string.isEmpty();
        return false;
    }
}
