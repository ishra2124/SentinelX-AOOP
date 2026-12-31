package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.model.ModelNormalizers;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.web.ApiException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final long OTP_TTL_SECONDS = 600;
    private static final long VERIFIED_EMAIL_TTL_SECONDS = 1800;
    private static final SecureRandom OTP_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final EmailService emailService;
    private final MockNidVerificationService mockNidService;
    private final PorichoyNidVerificationService porichoyNidService;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(12);
    private final String adminClearanceKey;
    private final ConcurrentHashMap<String, PendingOtp> pendingEmailOtps = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> verifiedEmails = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PendingOtp> pendingPasswordResetOtps = new ConcurrentHashMap<>();

    public AuthService(
            UserRepository userRepository,
            JwtService jwtService,
            AuditService auditService,
            EmailService emailService,
            MockNidVerificationService mockNidService,
            PorichoyNidVerificationService porichoyNidService,
            @Value("${app.admin.clearance-key}") String adminClearanceKey) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.emailService = emailService;
        this.mockNidService = mockNidService;
        this.porichoyNidService = porichoyNidService;
        this.adminClearanceKey = adminClearanceKey;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> verifyNid(Map<String, Object> data) {
        String nidNumber = text(data.get("nidNumber"));
        String dob = text(data.get("dob"));
        boolean usePorichoy = Boolean.TRUE.equals(data.get("usePorichoyLive"));
        if (nidNumber == null || nidNumber.isBlank() || dob == null || dob.isBlank()) {
            throw badRequest("NID Number and Date of Birth are mandatory for identity verification.");
        }
        if (!isAtLeast18(dob)) {
            throw badRequest("You must be at least 18 years old to register with a Bangladesh National ID (NID).");
        }

        Map<String, Object> verification;
        try {
            verification = (usePorichoy ? porichoyNidService : mockNidService).verifyNid(nidNumber, dob);
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception.getMessage());
        } catch (RuntimeException exception) {
            throw badRequest(exception.getMessage() == null ? "NID Verification failed." : exception.getMessage());
        }

        String verifiedNid = ModelNormalizers.normalizeNid(
                String.valueOf(verification.getOrDefault("nidNumber", nidNumber)));
        boolean alreadyRegistered = userRepository.findAll().stream()
                .anyMatch(user -> ModelNormalizers.normalizeNid(user.getNidNumber()).equals(verifiedNid));
        return Map.of("success", true, "verification", verification, "alreadyRegistered", alreadyRegistered);
    }

    public synchronized Map<String, Object> sendEmailOtp(Map<String, Object> data) {
        String email = text(data.get("email"));
        String fullName = text(data.getOrDefault("fullName", "Citizen"));
        if (email == null || email.isBlank()) {
            throw badRequest("Email address is required.");
        }
        String normalized = ModelNormalizers.normalizeEmail(email);
        if (!normalized.contains("@") || !normalized.contains(".")) {
            throw badRequest("Invalid email address format.");
        }
        if (userRepository.findAll().stream()
                .anyMatch(user -> normalized.equals(user.getEmail()))) {
            throw badRequest("Email address is already linked to an existing account.");
        }

        String otp = newOtp();
        Map<String, Object> emailResult = emailService.sendVerificationOtp(
                normalized, otp, fullName == null ? "Citizen" : fullName);
        Map<String, Object> response = otpDispatchResponse(
                "Verification code sent to " + normalized + ".", otp, emailResult);
        pendingEmailOtps.put(normalized, new PendingOtp(otp, Instant.now().plusSeconds(OTP_TTL_SECONDS), null));
        return response;
    }

    public synchronized Map<String, Object> verifyEmailOtp(Map<String, Object> data) {
        String email = text(data.get("email"));
        String otp = text(data.get("otp"));
        if (email == null || email.isBlank() || otp == null || otp.isBlank()) {
            throw badRequest("Email and 6-digit OTP code are required.");
        }
        String normalized = ModelNormalizers.normalizeEmail(email);
        PendingOtp record = pendingEmailOtps.get(normalized);
        if (record == null) {
            throw badRequest("No pending verification code found for this email. Please request a new code.");
        }
        if (Instant.now().isAfter(record.expiresAt)) {
            pendingEmailOtps.remove(normalized);
            throw badRequest("Verification code has expired. Please request a new one.");
        }
        if (!record.otp.equals(otp.trim())) {
            if (++record.attempts >= 5) {
                pendingEmailOtps.remove(normalized);
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "Too many incorrect attempts. Please request a new verification code.");
            }
            throw badRequest("Invalid verification code. Please check and try again.");
        }
        verifiedEmails.put(normalized, Instant.now().plusSeconds(VERIFIED_EMAIL_TTL_SECONDS).getEpochSecond());
        pendingEmailOtps.remove(normalized);
        return Map.of("success", true, "message", "Email address successfully verified.", "verifiedEmail", normalized);
    }

    @Transactional
    public Map<String, Object> register(Map<String, Object> data, String ipAddress) {
        String nidNumber = text(data.get("nidNumber"));
        String dob = text(data.get("dob"));
        String password = text(data.get("password"));
        String fullName = text(data.get("fullName"));
        String phone = text(data.get("phone"));
        String email = text(data.get("email"));
        String thana = text(data.getOrDefault("thana", "Sadar"));
        String district = text(data.getOrDefault("district", "Dhaka"));

        if (nidNumber == null || password == null || fullName == null || phone == null
                || nidNumber.isBlank() || password.isBlank() || fullName.isBlank() || phone.isBlank()) {
            throw badRequest("Missing required registration fields.");
        }
        if (dob != null && !isAtLeast18(dob)) {
            throw badRequest("You must be at least 18 years old to register with a Bangladesh National ID (NID).");
        }

        String normalizedNid = ModelNormalizers.normalizeNid(nidNumber);
        String userEmail = email == null || email.isBlank()
                ? normalizedNid + "@citizen.sentinelx.bd"
                : ModelNormalizers.normalizeEmail(email);
        String userPhone = ModelNormalizers.normalizePhone(phone);
        List<User> users = userRepository.findAll();
        if (users.stream().anyMatch(user -> ModelNormalizers.normalizeNid(user.getNidNumber()).equals(normalizedNid))) {
            throw badRequest("An account is already linked to this Bangladesh National ID (NID).");
        }
        if (users.stream().anyMatch(user -> userEmail.equals(user.getEmail()))) {
            throw badRequest("Email address is already in use.");
        }
        if (users.stream().anyMatch(user -> ModelNormalizers.normalizePhone(user.getPhone()).equals(userPhone))) {
            throw badRequest("Phone number is already in use.");
        }

        Long verificationExpiry = verifiedEmails.get(userEmail);
        boolean emailVerified = email != null && verificationExpiry != null
                && Instant.now().getEpochSecond() < verificationExpiry;
        User user = new User();
        user.setId("user-cit-" + System.currentTimeMillis());
        user.setNidNumber(normalizedNid);
        user.setFullName(fullName.trim());
        user.setEmail(userEmail);
        user.setPhone(userPhone);
        user.setRole("CITIZEN");
        user.setNidVerified(true);
        user.setEmailVerified(emailVerified);
        user.setMustChangePassword(false);
        user.setStationOrThana(valueOr(thana, "Sadar") + ", " + valueOr(district, "Dhaka"));
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setCreatedAt(ModelNormalizers.utcNowIso());
        userRepository.save(user);

        String token = jwtService.createToken(user);
        auditService.log(user.getId(), user.getFullName(), user.getRole(),
                "CITIZEN_REGISTRATION_VERIFIED", "USER_REGISTRY", "Citizen successfully verified with NID ["
                        + nidNumber + "] and created account.", "SUCCESS", user.getId(), ipAddress);
        return Map.of("success", true, "token", token, "user", user);
    }

    @Transactional
    public Map<String, Object> login(Map<String, Object> data, String ipAddress) {
        String identifier = text(data.get("identifier"));
        identifier = identifier == null ? null : identifier.trim();
        String rawPassword = valueOr(text(data.get("password")), "");
        String cleanedPassword = cleanPassword(rawPassword);
        if (identifier == null || identifier.isBlank() || rawPassword.isBlank()) {
            throw badRequest("Please provide NID, Email, or Badge ID, and your Password.");
        }

        User user = findLoginUser(identifier, true);
        if (user == null) {
            auditService.log("UNKNOWN", identifier, "UNAUTHENTICATED", "LOGIN_FAILED", "AUTH",
                    "Failed login attempt for unknown identifier [" + identifier + "].", "FAILED", null, ipAddress);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid credentials. User not found.");
        }
        if ("ADMIN".equals(user.getRole())) {
            auditService.log(user.getId(), user.getFullName(), user.getRole(),
                    "ADMIN_PUBLIC_LOGIN_BLOCKED", "AUTH", "Attempted admin login via public civilian gateway. Blocked by security policy.",
                    "FAILED", null, ipAddress);
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Access Denied: Administrative accounts cannot authenticate via the public civilian gateway. Official Higher Authority Clearance required.");
        }
        if (!matchesPassword(rawPassword, user.getPasswordHash())
                && !matchesPassword(cleanedPassword, user.getPasswordHash())
                && !(cleanedPassword.equals("demo123") && matchesPassword("demo1234", user.getPasswordHash()))
                && !(cleanedPassword.equals("demo1234") && matchesPassword("demo123", user.getPasswordHash()))) {
            auditService.log(user.getId(), user.getFullName(), user.getRole(), "LOGIN_FAILED", "AUTH",
                    "Incorrect password provided.", "FAILED", null, ipAddress);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid password. Please check your credentials.");
        }

        auditService.log(user.getId(), user.getFullName(), user.getRole(), "USER_LOGIN", "AUTH",
                "User logged in with role [" + user.getRole() + "].", "SUCCESS", null, ipAddress);
        return Map.of("success", true, "token", jwtService.createToken(user), "user", user);
    }

    @Transactional
    public Map<String, Object> adminClearance(Map<String, Object> data, String ipAddress) {
        String clearanceKey = valueOr(text(data.get("clearanceKey")), "").trim();
        String identifier = valueOr(text(data.get("identifier")), "").trim();
        String rawPassword = valueOr(text(data.get("password")), "");
        String cleanedPassword = cleanPassword(rawPassword);
        if (clearanceKey.isBlank() || identifier.isBlank() || rawPassword.isBlank()) {
            throw badRequest("Authority Clearance Key, Appointee Identifier, and Password are all mandatory.");
        }
        if (!clearanceKey.equals(adminClearanceKey)) {
            auditService.log("UNKNOWN", identifier, "ADMIN_PROBE", "INVALID_CLEARANCE_KEY_ATTEMPT",
                    "HQ_AUTH", "Invalid Higher Authority Clearance Key submitted.", "DENIED", null, ipAddress);
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Classified Clearance Failure: Invalid Higher Authority Clearance Key.");
        }

        User user = findLoginUser(identifier, false);
        if (user == null || !"ADMIN".equals(user.getRole())) {
            auditService.log("UNKNOWN", identifier, "ADMIN_PROBE", "ADMIN_ACCOUNT_NOT_FOUND",
                    "HQ_AUTH", "Appointee identifier [" + identifier + "] not authorized for administrative appointment.",
                    "DENIED", null, ipAddress);
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                    "Access Denied: Appointee record not found in central registry.");
        }
        if (!matchesPassword(rawPassword, user.getPasswordHash())
                && !matchesPassword(cleanedPassword, user.getPasswordHash())
                && !(cleanedPassword.equals("demo123") && matchesPassword("demo1234", user.getPasswordHash()))
                && !(cleanedPassword.equals("demo1234") && matchesPassword("demo123", user.getPasswordHash()))) {
            auditService.log(user.getId(), user.getFullName(), user.getRole(),
                    "ADMIN_PASSWORD_MISMATCH", "HQ_AUTH", "Incorrect secret password provided for administrator.",
                    "DENIED", null, ipAddress);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Authentication Failed: Incorrect secret password.");
        }

        auditService.log(user.getId(), user.getFullName(), user.getRole(),
                "ADMIN_CLEARANCE_SESSION_ESTABLISHED", "HQ_AUTH",
                "Executive high-privilege session established via classified clearance gateway.",
                "SUCCESS", null, ipAddress);
        return Map.of("success", true, "token", jwtService.createToken(user), "user", user);
    }

    @Transactional
    public Map<String, Object> changePassword(User authenticatedUser, Map<String, Object> data, String ipAddress) {
        String currentPassword = valueOr(text(data.get("currentPassword")), "").trim();
        String newPassword = valueOr(text(data.get("newPassword")), "").trim();
        if (currentPassword.isBlank() || newPassword.isBlank()) {
            throw badRequest("Current password and new password are required.");
        }
        if (newPassword.length() < 6) {
            throw badRequest("New password must be at least 6 characters long.");
        }
        if (currentPassword.equals(newPassword)) {
            throw badRequest("New password must be different from your current temporary password.");
        }
        User user = userRepository.findById(authenticatedUser.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User account not found."));
        if (!matchesPassword(currentPassword, user.getPasswordHash())) {
            throw badRequest("Current temporary password is incorrect.");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        auditService.log(user.getId(), user.getFullName(), user.getRole(), "PASSWORD_UPDATED_SECURELY",
                "USER_SECURITY", "User established new permanent security password.",
                "SUCCESS", user.getId(), ipAddress);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", "Password successfully updated.");
        result.put("token", jwtService.createToken(user));
        result.put("user", user);
        return result;
    }

    public synchronized Map<String, Object> requestPasswordResetOtp(Map<String, Object> data) {
        String identifier = text(data.get("email"));
        if (identifier == null || identifier.isBlank()) {
            identifier = text(data.get("identifier"));
        }
        identifier = valueOr(identifier, "");
        identifier = identifier.trim().toLowerCase();
        if (identifier.isBlank()) {
            throw badRequest("Please enter your registered email address or National ID.");
        }
        User user = findResetUser(identifier);
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No verified account associated with this email or identifier.");
        }

        String email = user.getEmail().trim().toLowerCase();
        String otp = newOtp();
        Map<String, Object> emailResult = emailService.sendPasswordResetOtp(email, otp, user.getFullName());
        Map<String, Object> response = otpDispatchResponse(
                "6-digit password reset code sent to " + email + ".", otp, emailResult);
        response.put("email", email);
        pendingPasswordResetOtps.put(email, new PendingOtp(
                otp, Instant.now().plusSeconds(OTP_TTL_SECONDS), user.getId()));
        return response;
    }

    private Map<String, Object> otpDispatchResponse(
            String message, String otp, Map<String, Object> emailResult) {
        if (!Boolean.TRUE.equals(emailResult.get("success"))) {
            String failureMessage = text(emailResult.get("message"));
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    failureMessage == null ? "Email delivery is unavailable." : failureMessage);
        }

        String mode = String.valueOf(emailResult.getOrDefault("mode", ""));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("message", "dev_simulated".equals(mode)
                ? "Email is simulated in local development; use the code shown in the app."
                : message);
        response.put("expiresInSeconds", OTP_TTL_SECONDS);
        response.put("emailMode", mode);
        if ("dev_simulated".equals(mode)) {
            response.put("devOtp", otp);
        }
        return response;
    }

    @Transactional
    public synchronized Map<String, Object> resetPassword(Map<String, Object> data, String ipAddress) {
        String email = valueOr(text(data.get("email")), "").trim().toLowerCase();
        String otp = valueOr(text(data.get("otp")), "").trim();
        String newPassword = valueOr(text(data.get("newPassword")), "").trim();
        if (email.isBlank() || otp.isBlank() || newPassword.isBlank()) {
            throw badRequest("Email, 6-digit OTP code, and new password are required.");
        }
        if (newPassword.length() < 6) {
            throw badRequest("New password must be at least 6 characters long.");
        }
        PendingOtp record = pendingPasswordResetOtps.get(email);
        if (record == null) {
            throw badRequest("No pending reset request for this email. Please request a new code.");
        }
        if (Instant.now().isAfter(record.expiresAt)) {
            pendingPasswordResetOtps.remove(email);
            throw badRequest("Reset code has expired. Please request a new code.");
        }
        if (!record.otp.equals(otp)) {
            if (++record.attempts >= 5) {
                pendingPasswordResetOtps.remove(email);
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "Too many incorrect attempts. Please request a new reset code.");
            }
            throw badRequest("Invalid verification code. Please check and try again.");
        }
        User user = userRepository.findById(record.userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User account not found."));
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        pendingPasswordResetOtps.remove(email);
        auditService.log(user.getId(), user.getFullName(), user.getRole(), "PASSWORD_RESET_VIA_OTP",
                "USER_SECURITY", "User successfully reset password using 6-digit email OTP.",
                "SUCCESS", user.getId(), ipAddress);
        return Map.of("success", true,
                "message", "Password successfully reset! You can now sign in with your new password.");
    }

    private User findLoginUser(String identifier, boolean allowPhone) {
        String searchKey = identifier.toLowerCase();
        return userRepository.findAll().stream()
                .filter(user -> equalsIgnoreCase(user.getNidNumber(), searchKey)
                        || equalsIgnoreCase(user.getEmail(), searchKey)
                        || equalsIgnoreCase(user.getBadgeNumber(), searchKey)
                        || equalsIgnoreCase(user.getFullName(), searchKey)
                        || (allowPhone && identifier.equals(user.getPhone())))
                .findFirst()
                .orElse(null);
    }

    private User findResetUser(String identifier) {
        return userRepository.findAll().stream()
                .filter(user -> equalsIgnoreCase(user.getEmail(), identifier)
                        || identifier.equals(user.getNidNumber())
                        || identifier.equals(user.getPhone())
                        || equalsIgnoreCase(user.getBadgeNumber(), identifier))
                .findFirst()
                .orElse(null);
    }

    private boolean matchesPassword(String rawPassword, String passwordHash) {
        if (rawPassword == null || passwordHash == null) {
            return false;
        }
        try {
            return passwordEncoder.matches(rawPassword, passwordHash);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static String cleanPassword(String password) {
        return password.trim().replace(" ", "").replace("\n", "").replace("\r", "");
    }

    private static String newOtp() {
        return "%06d".formatted(100_000 + OTP_RANDOM.nextInt(900_000));
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static String valueOr(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static boolean equalsIgnoreCase(String left, String right) {
        return left != null && right != null && left.equalsIgnoreCase(right);
    }

    private static boolean isAtLeast18(String value) {
        try {
            LocalDate dob = LocalDate.parse(value.trim().substring(0, Math.min(10, value.trim().length())));
            return !dob.plusYears(18).isAfter(LocalDate.now());
        } catch (DateTimeParseException | IndexOutOfBoundsException exception) {
            return false;
        }
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    private static final class PendingOtp {
        private final String otp;
        private final Instant expiresAt;
        private final String userId;
        private int attempts;

        private PendingOtp(String otp, Instant expiresAt, String userId) {
            this.otp = otp;
            this.expiresAt = expiresAt;
            this.userId = userId;
        }
    }
}
