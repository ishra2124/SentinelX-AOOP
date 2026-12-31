package bd.sentinelx.service;

import jakarta.mail.internet.MimeMessage;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String smtpHost;
    private final String smtpUser;
    private final String smtpPassword;
    private final boolean devMode;
    private final String fromEmail;
    private final String fromName;
    private final String frontendUrl;

    public EmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${spring.mail.host:smtp.gmail.com}") String smtpHost,
            @Value("${spring.mail.username:}") String smtpUser,
            @Value("${spring.mail.password:}") String smtpPassword,
            @Value("${app.mail.dev-mode:false}") boolean devMode,
            @Value("${app.mail.from:no-reply@sentinelx.gov.bd}") String fromEmail,
            @Value("${app.mail.from-name:SentinelX National Command}") String fromName,
            @Value("${FRONTEND_URL:http://localhost:3000}") String frontendUrl) {
        this.mailSenderProvider = mailSenderProvider;
        this.smtpHost = smtpHost;
        this.smtpUser = smtpUser;
        this.smtpPassword = smtpPassword;
        this.devMode = devMode;
        this.fromEmail = fromEmail;
        this.fromName = fromName;
        this.frontendUrl = frontendUrl;
    }

    public boolean isSmtpConfigured() {
        return !smtpHost.isBlank() && !smtpUser.isBlank() && !smtpPassword.isBlank();
    }

    public Map<String, Object> sendVerificationOtp(String toEmail, String otpCode, String recipientName) {
        return sendEmail(toEmail, "SentinelX Security Code: " + otpCode,
                "Dear " + recipientName + ",\n\nYour SentinelX verification code is: " + otpCode
                        + "\n\nThis code expires in 10 minutes.",
                "Identity Verification Code");
    }

    public Map<String, Object> sendPasswordResetOtp(String toEmail, String otpCode, String recipientName) {
        return sendEmail(toEmail, "SentinelX Password Reset Code: " + otpCode,
                "Dear " + recipientName + ",\n\nYour 6-digit password reset code is: " + otpCode
                        + "\n\nThis code expires in 10 minutes.",
                "Password Reset Verification");
    }

    public Map<String, Object> sendTemporaryPassword(
            String toEmail, String fullName, String role, String designation, String badge,
            String stationOrThana, String temporaryPassword) {
        String text = "Dear " + fullName + ",\n\nYour SentinelX " + role + " account is ready.\n"
                + "Designation: " + valueOr(designation, "N/A") + "\n"
                + "Badge: " + valueOr(badge, "N/A") + "\n"
                + "Station: " + valueOr(stationOrThana, "N/A") + "\n"
                + "Temporary password: " + temporaryPassword + "\n"
                + "Sign in at " + frontendUrl + " and change your password.";
        return sendEmail(toEmail, "SentinelX Official Account Credentials", text, "Official Account Credentials");
    }

    public Map<String, Object> sendCaseStatusUpdate(
            String toEmail, String recipientName, String caseId, String caseTitle, String newStatus,
            String officerName, String officerStation, String note) {
        String readableStatus = newStatus == null ? "" : newStatus.replace('_', ' ').toLowerCase();
        String text = "Dear " + recipientName + ",\n\n"
                + "Case Tracking ID: " + caseId + "\n"
                + "Incident Title: " + caseTitle + "\n"
                + "Updated Status: " + readableStatus + "\n"
                + "Handling Officer: " + valueOr(officerName, "Duty Officer") + "\n"
                + "Police Station: " + valueOr(officerStation, "Local Police Station") + "\n"
                + "Officer Note: " + valueOr(note, "Investigation progressing in accordance with standard procedure.")
                + "\n\n" + frontendUrl;
        return sendEmail(toEmail, "Case Update [" + caseId + "]: " + readableStatus + " - Bangladesh Police",
                text, "Investigation Status Update");
    }

    private Map<String, Object> sendEmail(String toEmail, String subject, String text, String heading) {
        String recipient = toEmail == null ? "" : toEmail.trim();
        if (isSmtpConfigured()) {
            try {
                JavaMailSender sender = mailSenderProvider.getObject();
                MimeMessage message = sender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                helper.setTo(recipient);
                helper.setFrom(fromEmail, fromName);
                helper.setSubject(subject);
                helper.setText(text, "<html><body><h2>" + escapeHtml(heading)
                        + "</h2><pre style=\"font-family:Arial,sans-serif;white-space:pre-wrap\">"
                        + escapeHtml(text) + "</pre></body></html>");
                sender.send(message);
                return result(true, "smtp", recipient, "Email successfully sent to " + recipient + ".");
            } catch (MailException | jakarta.mail.MessagingException | java.io.UnsupportedEncodingException exception) {
                LOGGER.error("SMTP dispatch failed.", exception);
                if (!devMode) {
                    return result(false, "smtp_failed", recipient, "Email delivery failed. Check the SMTP settings.");
                }
            }
        }

        if (!devMode) {
            LOGGER.warn("SMTP is not configured; email was not sent.");
            return result(false, "smtp_not_configured", recipient,
                    "Email delivery is not configured. Set the SMTP settings and try again.");
        }

        LOGGER.info("SentinelX development email simulator: to={}, subject={}", recipient, subject);
        return result(true, "dev_simulated", recipient,
                "[Dev Mode] Email simulated for " + recipient + ". Use the development code shown in the app.");
    }

    private static Map<String, Object> result(boolean success, String mode, String recipient, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", success);
        result.put("mode", mode);
        result.put("recipient", recipient);
        result.put("message", message);
        return result;
    }

    private static String valueOr(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
