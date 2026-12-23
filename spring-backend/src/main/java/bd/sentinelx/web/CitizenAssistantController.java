package bd.sentinelx.web;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.service.ChatbotService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/citizen")
public class CitizenAssistantController {

    private static final String[] ALLOWED_ROLES = {"CITIZEN", "POLICE", "CONSUMER_RIGHTS", "ADMIN"};

    private final AuthContext authContext;
    private final ChatbotService chatbotService;

    public CitizenAssistantController(AuthContext authContext, ChatbotService chatbotService) {
        this.authContext = authContext;
        this.chatbotService = chatbotService;
    }

    @PostMapping("/assistant")
    public Map<String, Object> askAssistant(@RequestBody(required = false) Map<String, Object> body) {
        User user = authContext.requireRoles(ALLOWED_ROLES);
        Map<String, Object> payload = body == null ? Map.of() : body;
        Object rawMessage = payload.get("message");
        Object rawHistory = payload.get("history");
        String message = rawMessage == null ? "" : rawMessage.toString();
        List<Map<String, Object>> history = rawHistory instanceof List<?> items
                ? items.stream()
                    .filter(Map.class::isInstance)
                    .map(item -> (Map<String, Object>) item)
                    .toList()
                : List.of();

        Map<String, Object> result = chatbotService.processMessage(user, message, history);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.putAll(result);
        return response;
    }
}
