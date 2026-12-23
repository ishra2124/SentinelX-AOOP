package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
public class AuthContext {

    public static final String USER_ATTRIBUTE = "authenticatedUser";

    private final AuditService auditService;

    public AuthContext(AuditService auditService) {
        this.auditService = auditService;
    }

    public User currentUser() {
        HttpServletRequest request = currentRequest();
        Object value = request.getAttribute(USER_ATTRIBUTE);
        if (value instanceof User user) {
            return user;
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "Authentication required.");
    }

    public User requireRoles(String... allowedRoles) {
        User user = currentUser();
        Set<String> roles = Arrays.stream(allowedRoles).collect(Collectors.toSet());
        if (!roles.contains(user.getRole())) {
            HttpServletRequest request = currentRequest();
            auditService.log(
                    user.getId(),
                    user.getFullName(),
                    user.getRole(),
                    "UNAUTHORIZED_RESOURCE_ACCESS_ATTEMPT",
                    request.getRequestURI(),
                    "Access to role-restricted endpoint [" + String.join(", ", allowedRoles)
                            + "] was blocked for user with role [" + user.getRole() + "].",
                    "DENIED",
                    null,
                    request.getRemoteAddr());
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Forbidden: This resource is strictly restricted to "
                            + String.join(" / ", allowedRoles)
                            + " personnel. Your current role is " + user.getRole() + ".");
        }
        return user;
    }

    private static HttpServletRequest currentRequest() {
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        return attributes.getRequest();
    }
}
