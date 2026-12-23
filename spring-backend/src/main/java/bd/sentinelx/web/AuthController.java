package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/verify-nid")
    public Map<String, Object> verifyNid(@RequestBody(required = false) Map<String, Object> body) {
        return authService.verifyNid(body == null ? Map.of() : body);
    }

    @PostMapping("/send-email-otp")
    public Map<String, Object> sendEmailOtp(@RequestBody(required = false) Map<String, Object> body) {
        return authService.sendEmailOtp(body == null ? Map.of() : body);
    }

    @PostMapping("/verify-email-otp")
    public Map<String, Object> verifyEmailOtp(@RequestBody(required = false) Map<String, Object> body) {
        return authService.verifyEmailOtp(body == null ? Map.of() : body);
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.register(body == null ? Map.of() : body, request.getRemoteAddr()));
    }

    @PostMapping("/login")
    public Map<String, Object> login(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        return authService.login(body == null ? Map.of() : body, request.getRemoteAddr());
    }

    @PostMapping("/admin-clearance")
    public Map<String, Object> adminClearance(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        return authService.adminClearance(body == null ? Map.of() : body, request.getRemoteAddr());
    }

    @GetMapping("/me")
    public Map<String, Object> currentProfile(@RequestAttribute(AuthContext.USER_ATTRIBUTE) User user) {
        return Map.of("success", true, "user", user);
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(
            @RequestAttribute(AuthContext.USER_ATTRIBUTE) User user,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        return authService.changePassword(user, body == null ? Map.of() : body, request.getRemoteAddr());
    }

    @PostMapping("/forgot-password/request-otp")
    public Map<String, Object> requestPasswordResetOtp(@RequestBody(required = false) Map<String, Object> body) {
        return authService.requestPasswordResetOtp(body == null ? Map.of() : body);
    }

    @PostMapping("/forgot-password/reset")
    public Map<String, Object> resetPassword(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        return authService.resetPassword(body == null ? Map.of() : body, request.getRemoteAddr());
    }
}
