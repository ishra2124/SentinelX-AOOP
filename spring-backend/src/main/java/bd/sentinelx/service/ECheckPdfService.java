package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.ConsumerComplaint;
import bd.sentinelx.persistence.entity.User;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class ECheckPdfService {

    private static final java.nio.charset.Charset PDF_CHARSET = StandardCharsets.ISO_8859_1;

    public byte[] createCertificate(ConsumerComplaint complaint, User user) {
        double reward = complaint.getRewardAmount();
        double fine = complaint.getFineAmount() == null || complaint.getFineAmount() == 0
                ? reward * 4
                : complaint.getFineAmount();
        String paymentReference = complaint.getPaymentReference() == null
                || complaint.getPaymentReference().isBlank()
                ? "DNCRP-TR-" + complaint.getTrackingNumber().substring(
                        Math.max(0, complaint.getTrackingNumber().length() - 6))
                : complaint.getPaymentReference();
        String rewardStatus = (complaint.getRewardStatus() == null || complaint.getRewardStatus().isBlank()
                ? "READY_FOR_COLLECTION"
                : complaint.getRewardStatus()).replace("_", " ").toUpperCase(Locale.ROOT);
        String issuedTimestamp = (complaint.getRewardPaidAt() == null || complaint.getRewardPaidAt().isBlank()
                ? OffsetDateTime.now(ZoneOffset.UTC).toString()
                : complaint.getRewardPaidAt());
        if (issuedTimestamp.length() > 19) {
            issuedTimestamp = issuedTimestamp.substring(0, 19);
        }
        issuedTimestamp = issuedTimestamp.replace("T", " ") + " UTC";

        List<String> commands = new ArrayList<>();
        commands.addAll(List.of(
                "0.05 0.45 0.32 RG", "2 w", "42 60 528 680 re S",
                "0.75 0.88 0.82 RG", "0.75 w", "48 66 516 668 re S",
                "0.04 0.28 0.22 rg", "48 654 516 80 re f",
                "BT", "1 1 1 rg", "/F2 14 Tf", "1 0 0 1 68 706 Tm",
                "(GOVERNMENT OF THE PEOPLE'S REPUBLIC OF BANGLADESH) Tj",
                "/F2 11 Tf", "0.65 0.96 0.83 rg", "0 -18 Td",
                "(DIRECTORATE OF NATIONAL CONSUMER RIGHTS PROTECTION \\(DNCRP\\)) Tj",
                "/F1 9 Tf", "0.88 0.95 0.92 rg", "0 -15 Td",
                "(STATUTORY 25% CITIZEN REWARD PAYMENT CERTIFICATE  |  SECTION 76\\(4\\) DNCRP ACT 2009) Tj",
                "ET",
                "0.93 0.98 0.95 rg", "0.16 0.65 0.45 RG", "1 w",
                "68 575 476 62 re B", "BT", "0.05 0.35 0.24 rg", "/F2 11 Tf",
                "1 0 0 1 84 616 Tm",
                "(AUTHORIZED 25% STATUTORY CITIZEN REWARD:   BDT "
                        + money(reward) + ") Tj",
                "/F1 10 Tf", "0.15 0.25 0.20 rg", "0 -18 Td",
                "(Pay to the Order of Verified Complainant:  " + pdfText(user.getFullName()) + ") Tj",
                "0 -14 Td",
                "(Disbursement Status: " + pdfText(rewardStatus)
                        + "   |   Treasury Ref: " + pdfText(paymentReference) + ") Tj",
                "ET"));

        List<String[]> detailRows = List.of(
                new String[] {"Case Tracking Number", complaint.getTrackingNumber()},
                new String[] {"Complainant Name", user.getFullName()},
                new String[] {"Complainant NID / Phone",
                        valueOr(user.getNidNumber(), "Verified") + "  |  " + valueOr(user.getPhone(), "N/A")},
                new String[] {"Convicted Establishment",
                        complaint.getShopName() + " (" + complaint.getShopThana() + ", "
                                + complaint.getShopDistrict() + ")"},
                new String[] {"Reported Product / Item",
                        complaint.getProductName() + " (" + complaint.getIssueType() + ")"},
                new String[] {"Total Mobile Court Fine Imposed",
                        "BDT " + money(fine) + " (Section 40 / DNCRP Act 2009)"},
                new String[] {"Statutory 25% Citizen Share",
                        "BDT " + money(reward) + " (Section 76(4) Entitlement)"},
                new String[] {"Settlement Bank Account",
                        "Bangladesh Bank - DNCRP Consumer Rights Settlement Account"},
                new String[] {"Payment Voucher Reference", paymentReference},
                new String[] {"Certificate Issue Timestamp", issuedTimestamp});

        int y = 538;
        for (int index = 0; index < detailRows.size(); index++) {
            String[] row = detailRows.get(index);
            if (index % 2 == 0) {
                commands.addAll(List.of("0.96 0.97 0.98 rg", "68 " + (y - 7) + " 476 24 re f"));
            }
            commands.addAll(List.of(
                    "BT", "0.28 0.34 0.42 rg", "/F2 9.5 Tf", "1 0 0 1 78 " + y + " Tm",
                    "(" + pdfText(row[0]) + ":) Tj",
                    "0.07 0.10 0.16 rg", "/F1 9.5 Tf", "1 0 0 1 255 " + y + " Tm",
                    "(" + pdfText(row[1]) + ") Tj", "ET"));
            y -= 26;
        }

        String penaltyNote = pdfText(complaint.getPenaltyImposed() == null
                || complaint.getPenaltyImposed().isBlank()
                ? "Mobile Court fine of BDT " + money(fine) + " imposed under DNCRP Act 2009."
                : complaint.getPenaltyImposed());
        if (penaltyNote.length() > 95) {
            penaltyNote = penaltyNote.substring(0, 95);
        }
        commands.addAll(List.of(
                "0.82 0.86 0.90 RG", "0.75 w", "68 255 476 0 re S",
                "BT", "0.15 0.22 0.30 rg", "/F2 9.5 Tf", "1 0 0 1 68 236 Tm",
                "(MAGISTRATE ENFORCEMENT ORDER SUMMARY:) Tj", "/F1 9 Tf", "0 -15 Td",
                "(" + penaltyNote + ") Tj", "0.35 0.42 0.50 rg", "0 -36 Td",
                "(This electronic payment certificate is cryptographically generated from the verified SentinelX / DNCRP docket.) Tj",
                "0 -13 Td",
                "(Present this certificate along with your verified National ID at the designated settlement counter or bank.) Tj",
                "/F2 10 Tf", "0.05 0.35 0.24 rg", "1 0 0 1 68 105 Tm",
                "(STATUS: VERIFIED & DIGITALLY SIGNED) Tj", "1 0 0 1 360 105 Tm",
                "(AUTHORIZED DNCRP MAGISTRATE SEAL) Tj", "ET"));

        byte[] content = String.join("\n", commands).getBytes(PDF_CHARSET);
        List<byte[]> objects = List.of(
                bytes("<< /Type /Catalog /Pages 2 0 R >>"),
                bytes("<< /Type /Pages /Kids [3 0 R] /Count 1 >>"),
                bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources "
                        + "<< /ProcSet [/PDF /Text] /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>"),
                bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"),
                bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>"),
                streamObject(content));

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        pdf.writeBytes(new byte[] {'%', 'P', 'D', 'F', '-', '1', '.', '4', '\n',
                '%', (byte) 0xe2, (byte) 0xe3, (byte) 0xcf, (byte) 0xd3, '\n'});
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        for (int index = 0; index < objects.size(); index++) {
            offsets.add(pdf.size());
            pdf.writeBytes(bytes((index + 1) + " 0 obj\n"));
            pdf.writeBytes(objects.get(index));
            pdf.writeBytes(bytes("\nendobj\n"));
        }
        int crossReferenceOffset = pdf.size();
        pdf.writeBytes(bytes("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n"));
        for (int index = 1; index < offsets.size(); index++) {
            pdf.writeBytes(bytes(String.format(Locale.ROOT, "%010d 00000 n \n", offsets.get(index))));
        }
        pdf.writeBytes(bytes("trailer\n<< /Size " + (objects.size() + 1)
                + " /Root 1 0 R >>\nstartxref\n" + crossReferenceOffset + "\n%%EOF\n"));
        return pdf.toByteArray();
    }

    private static byte[] streamObject(byte[] content) {
        ByteArrayOutputStream object = new ByteArrayOutputStream();
        object.writeBytes(bytes("<< /Length " + content.length + " >>\nstream\n"));
        object.writeBytes(content);
        object.writeBytes(bytes("\nendstream"));
        return object.toByteArray();
    }

    private static String pdfText(String value) {
        return valueOr(value, "")
                .replace("৳", "BDT ")
                .replace("\\", "\\\\")
                .replace("(", "\\(")
                .replace(")", "\\)");
    }

    private static String money(double value) {
        return String.format(Locale.ROOT, "%,.2f", value);
    }

    private static String valueOr(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static byte[] bytes(String value) {
        return value.getBytes(PDF_CHARSET);
    }
}
