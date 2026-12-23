package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.service.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class AuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public AuthenticationFilter(
            JwtService jwtService,
            UserRepository userRepository,
            ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (!path.startsWith("/api/") || "OPTIONS".equalsIgnoreCase(method)
                || "/api/health".equals(path)) {
            return true;
        }
        if (!path.startsWith("/api/auth/")) {
            return false;
        }
        return "POST".equalsIgnoreCase(method) && switch (path) {
            case "/api/auth/verify-nid",
                    "/api/auth/send-email-otp",
                    "/api/auth/verify-email-otp",
                    "/api/auth/register",
                    "/api/auth/login",
                    "/api/auth/admin-clearance",
                    "/api/auth/forgot-password/request-otp",
                    "/api/auth/forgot-password/reset" -> true;
            default -> false;
        };
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            writeUnauthorized(response, "Unauthorized: Authentication token missing or invalid.");
            return;
        }

        Map<String, Object> claims;
        try {
            String token = authorization.substring("Bearer ".length()).split(" ", -1)[0];
            claims = jwtService.decode(token);
        } catch (JwtService.ExpiredTokenException exception) {
            writeUnauthorized(response, "Unauthorized: Token expired.");
            return;
        } catch (JwtService.InvalidTokenException exception) {
            writeUnauthorized(response, "Unauthorized: Token verification failed.");
            return;
        }

        Object id = claims.get("id");
        User user = id == null ? null : userRepository.findById(id.toString()).orElse(null);
        if (user == null) {
            writeUnauthorized(response, "Unauthorized: User account not found or deactivated.");
            return;
        }
        request.setAttribute(AuthContext.USER_ATTRIBUTE, user);
        filterChain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), Map.of("error", message));
    }
}
