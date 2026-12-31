package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mail.javamail.JavaMailSender;

class EmailServiceTest {

    @Test
    void simulatesEmailWhenSmtpIsMissingInDevelopmentMode() {
        EmailService emailService = new EmailService(
                noMailSender(), "smtp.gmail.com", "", "", true,
                "no-reply@example.com", "SentinelX", "http://localhost:3000");

        Map<String, Object> result = emailService.sendVerificationOtp(
                "citizen@example.com", "123456", "Test Citizen");

        assertTrue((Boolean) result.get("success"));
        assertEquals("dev_simulated", result.get("mode"));
    }

    @Test
    void reportsMissingSmtpInsteadOfSimulatingOutsideDevelopmentMode() {
        EmailService emailService = new EmailService(
                noMailSender(), "smtp.gmail.com", "", "", false,
                "no-reply@example.com", "SentinelX", "http://localhost:3000");

        Map<String, Object> result = emailService.sendVerificationOtp(
                "citizen@example.com", "123456", "Test Citizen");

        assertEquals(false, result.get("success"));
        assertEquals("smtp_not_configured", result.get("mode"));
        assertFalse(((String) result.get("message")).isBlank());
    }

    private static ObjectProvider<JavaMailSender> noMailSender() {
        return new DefaultListableBeanFactory().getBeanProvider(JavaMailSender.class);
    }
}
