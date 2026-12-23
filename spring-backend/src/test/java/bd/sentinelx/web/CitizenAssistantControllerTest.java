package bd.sentinelx.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.service.ChatbotService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CitizenAssistantControllerTest {
    private AuthContext authContext;
    private ChatbotService chatbotService;
    private CitizenAssistantController controller;
    private User user;

    @BeforeEach
    void setUp() {
        authContext = mock(AuthContext.class);
        chatbotService = mock(ChatbotService.class);
        controller = new CitizenAssistantController(authContext, chatbotService);
        user = new User();
        user.setId("user-1");
        user.setFullName("Test User");
        user.setRole("CONSUMER_RIGHTS");
        when(authContext.requireRoles(any(String[].class))).thenReturn(user);
    }

    @Test
    void assistantPreservesPayloadAndAllCivilRoleGate() {
        Map<String, Object> serviceResult = new LinkedHashMap<>();
        serviceResult.put("reply", "Reply");
        serviceResult.put("engine", "Engine");
        serviceResult.put("actions", List.of());
        serviceResult.put("suggestions", List.of("Track my latest case"));
        when(chatbotService.processMessage(eq(user), eq("hello"),
                org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(serviceResult);

        Map<String, Object> result = controller.askAssistant(Map.of(
                "message", "hello",
                "history", List.of(Map.of("sender", "user", "text", "hi"))));

        assertEquals(true, result.get("success"));
        assertEquals("Reply", result.get("reply"));
        assertEquals("Engine", result.get("engine"));
        verify(authContext).requireRoles("CITIZEN", "POLICE", "CONSUMER_RIGHTS", "ADMIN");
    }

    @Test
    void assistantDefaultsMissingMessageAndHistory() {
        when(chatbotService.processMessage(eq(user), eq(""),
                eq(List.of()))).thenReturn(Map.of(
                        "reply", "Hello",
                        "engine", "Local",
                        "actions", List.of(),
                        "suggestions", List.of()));

        Map<String, Object> result = controller.askAssistant(Map.of());

        assertEquals("Hello", result.get("reply"));
        verify(chatbotService).processMessage(eq(user), eq(""), eq(List.of()));
    }
}
