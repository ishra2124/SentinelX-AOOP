package bd.sentinelx.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bd.sentinelx.persistence.entity.NotificationItem;
import bd.sentinelx.persistence.repository.NotificationItemRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NotificationServiceTest {

    private NotificationItemRepository notificationRepository;
    private NotificationService notificationService;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationItemRepository.class);
        notificationService = new NotificationService(notificationRepository, mock(UserRepository.class));
    }

    @Test
    void createsTypedEmergencyNotificationWithUnreadState() {
        when(notificationRepository.save(org.mockito.ArgumentMatchers.any(NotificationItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        NotificationItem saved = notificationService.createSosNotification(
                "citizen-1", "SOS active", "Dispatch notified", "sos-1");

        assertEquals("citizen-1", saved.getUserId());
        assertEquals("SOS_UPDATE", saved.getType());
        assertEquals("EMERGENCY", saved.getSeverity());
        assertEquals("sos-1", saved.getRelatedId());
        assertFalse(saved.getIsRead());
        assertTrue(saved.getId().startsWith("notif-"));
    }

    @Test
    void notificationCanOnlyBeMarkedReadByItsRecipient() {
        NotificationItem notification = new NotificationItem();
        notification.setUserId("citizen-1");
        when(notificationRepository.findById("notif-1")).thenReturn(Optional.of(notification));

        assertFalse(notificationService.markAsRead("notif-1", "citizen-2"));
        verify(notificationRepository, never()).save(notification);

        assertTrue(notificationService.markAsRead("notif-1", "citizen-1"));
        assertTrue(notification.getIsRead());
        verify(notificationRepository).save(notification);
    }
}
