package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.web.ApiException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AuthServiceTest {

    private UserRepository userRepository;
    private JwtService jwtService;
    private AuditService auditService;
    private EmailService emailService;
    private MockNidVerificationService mockNidService;
    private PorichoyNidVerificationService porichoyNidService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        jwtService = mock(JwtService.class);
        auditService = mock(AuditService.class);
        emailService = mock(EmailService.class);
        mockNidService = mock(MockNidVerificationService.class);
        porichoyNidService = mock(PorichoyNidVerificationService.class);
        when(jwtService.createToken(any(User.class))).thenReturn("signed-token");
        when(emailService.sendVerificationOtp(anyString(), anyString(), anyString()))
                .thenReturn(Map.of("success", true, "mode", "dev_simulated"));
        when(emailService.sendPasswordResetOtp(anyString(), anyString(), anyString()))
                .thenReturn(Map.of("success", true, "mode", "dev_simulated"));
        authService = new AuthService(userRepository, jwtService, auditService, emailService,
                mockNidService, porichoyNidService, "test-clearance-key");
    }

    @Test
    void emailVerificationOtpAllowsRegistrationAndPersistsOnlyBcryptPassword() {
        Map<String, Object> sent = authService.sendEmailOtp(Map.of(
                "email", " Citizen@Example.com ",
                "fullName", "Test Citizen"));
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationOtp(
                org.mockito.ArgumentMatchers.eq("citizen@example.com"), otpCaptor.capture(), anyString());

        Map<String, Object> verified = authService.verifyEmailOtp(Map.of(
                "email", "CITIZEN@example.com",
                "otp", otpCaptor.getValue()));
        Map<String, Object> registered = authService.register(Map.of(
                "nidNumber", "19922692015000123",
                "dob", "1992-05-14",
                "password", "passphrase",
                "fullName", "Test Citizen",
                "phone", "01700000001",
                "email", "citizen@example.com"), "127.0.0.1");

        User user = (User) registered.get("user");
        assertEquals(true, sent.get("success"));
        assertEquals("dev_simulated", sent.get("emailMode"));
        assertTrue(((String) sent.get("devOtp")).matches("\\d{6}"));
        assertEquals(true, verified.get("success"));
        assertTrue(user.isEmailVerified());
        assertTrue(new BCryptPasswordEncoder(12).matches("passphrase", user.getPasswordHash()));
        assertFalse("passphrase".equals(user.getPasswordHash()));
        assertEquals("signed-token", registered.get("token"));
    }

    @Test
    void emailVerificationOtpIsNotReturnedWhenSmtpDeliverySucceeds() {
        when(emailService.sendVerificationOtp(anyString(), anyString(), anyString()))
                .thenReturn(Map.of("success", true, "mode", "smtp"));

        Map<String, Object> sent = authService.sendEmailOtp(Map.of("email", "citizen@example.com"));

        assertEquals("smtp", sent.get("emailMode"));
        assertFalse(sent.containsKey("devOtp"));
    }

    @Test
    void emailVerificationOtpIsNotSavedWhenEmailDeliveryFails() {
        when(emailService.sendVerificationOtp(anyString(), anyString(), anyString()))
                .thenReturn(Map.of(
                        "success", false,
                        "mode", "smtp_not_configured",
                        "message", "SMTP settings are missing."));

        ApiException failure = assertThrows(ApiException.class,
                () -> authService.sendEmailOtp(Map.of("email", "citizen@example.com")));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failure.getStatus());
        assertTrue(failure.getMessage().contains("SMTP settings are missing"));
        ApiException verifyFailure = assertThrows(ApiException.class,
                () -> authService.verifyEmailOtp(Map.of("email", "citizen@example.com", "otp", "000000")));
        assertTrue(verifyFailure.getMessage().contains("No pending verification code"));
    }

    @Test
    void fiveIncorrectEmailOtpsInvalidateThePendingCode() {
        authService.sendEmailOtp(Map.of("email", "citizen@example.com"));
        ApiException lastFailure = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                authService.verifyEmailOtp(Map.of("email", "citizen@example.com", "otp", "000000"));
            } catch (ApiException exception) {
                lastFailure = exception;
            }
        }

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, lastFailure.getStatus());
        ApiException retry = assertThrows(ApiException.class, () -> authService.verifyEmailOtp(
                Map.of("email", "citizen@example.com", "otp", "000000")));
        assertTrue(retry.getMessage().contains("No pending verification code"));
    }

    @Test
    void publicLoginRefusesAdministratorAccountsAndAuditsTheAttempt() {
        User admin = new User();
        admin.setId("admin-1");
        admin.setFullName("Admin User");
        admin.setRole("ADMIN");
        admin.setEmail("admin@example.com");
        when(userRepository.findAll()).thenReturn(List.of(admin));

        ApiException exception = assertThrows(ApiException.class,
                () -> authService.login(Map.of("identifier", "admin@example.com", "password", "secret"), "127.0.0.1"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        verify(auditService).log(
                "admin-1", "Admin User", "ADMIN", "ADMIN_PUBLIC_LOGIN_BLOCKED", "AUTH",
                "Attempted admin login via public civilian gateway. Blocked by security policy.",
                "FAILED", null, "127.0.0.1");
        verify(jwtService, never()).createToken(any(User.class));
    }
}
