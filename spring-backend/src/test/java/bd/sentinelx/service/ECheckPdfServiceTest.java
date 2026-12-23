package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.User;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ECheckPdfServiceTest {

    @Test
    void createsValidPdfCertificateWithCaseAndRewardDetails() {
        ConsumerComplaint complaint = new ConsumerComplaint();
        complaint.setTrackingNumber("DNCRP-DHA-2026-1234");
        complaint.setShopName("Example Store");
        complaint.setShopThana("Dhanmondi");
        complaint.setShopDistrict("Dhaka");
        complaint.setProductName("Rice");
        complaint.setIssueType("PRICE_GOUGING");
        complaint.setRewardAmount(250.0);
        complaint.setFineAmount(1000.0);
        complaint.setRewardStatus("READY_FOR_COLLECTION");
        complaint.setPaymentReference("TREASURY-123");

        User user = new User();
        user.setFullName("Test Citizen");
        user.setNidNumber("19922692015000123");
        user.setPhone("+8801700000001");

        String pdf = new String(new ECheckPdfService().createCertificate(complaint, user),
                StandardCharsets.ISO_8859_1);

        assertTrue(pdf.startsWith("%PDF-1.4"));
        assertTrue(pdf.contains("DNCRP-DHA-2026-1234"));
        assertTrue(pdf.contains("Test Citizen"));
        assertTrue(pdf.contains("BDT 250.00"));
        assertTrue(pdf.contains("xref"));
        assertTrue(pdf.endsWith("%%EOF\n"));
    }
}
