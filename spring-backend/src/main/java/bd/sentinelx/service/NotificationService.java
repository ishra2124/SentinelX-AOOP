package bd.sentinelx.service;

import bd.sentinelx.persistence.entity.NotificationItem;
import bd.sentinelx.persistence.entity.User;
import bd.sentinelx.persistence.repository.NotificationItemRepository;
import bd.sentinelx.persistence.repository.UserRepository;
import bd.sentinelx.persistence.model.ModelNormalizers;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {

    private final NotificationItemRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationService(
            NotificationItemRepository notificationRepository,
            UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    public NotificationItem createCaseNotification(String userId, String title, String message, String relatedId) {
        return create(userId, "CASE_STATUS", title, message, "INFO", relatedId);
    }

    public List<NotificationItem> notifyPoliceThana(
            List<User> officers, String title, String message, String relatedId) {
        return officers.stream()
                .map(officer -> createCaseNotification(officer.getId(), title, message, relatedId))
                .toList();
    }

    public NotificationItem createComplaintNotification(
            String userId, String title, String message, String relatedId) {
        return create(userId, "COMPLAINT_UPDATE", title, message, "INFO", relatedId);
    }

    public NotificationItem createRewardNotification(
            String userId, String title, String message, String relatedId) {
        return create(userId, "REWARD_COMPENSATION", title, message, "INFO", relatedId);
    }

    public NotificationItem createSosNotification(
            String userId, String title, String message, String relatedId) {
        return create(userId, "SOS_UPDATE", title, message, "EMERGENCY", relatedId);
    }

    public void broadcastEmergencyAlert(String alertTitle, String alertMessage, String alertId) {
        long timestamp = System.currentTimeMillis();
        List<NotificationItem> notifications = userRepository.findAll().stream()
                .map(user -> {
                    NotificationItem item = new NotificationItem();
                    item.setId("notif-alert-" + timestamp + "-" + user.getId());
                    item.setUserId(user.getId());
                    item.setType("EMERGENCY_ALERT");
                    item.setTitle("🚨 EMERGENCY ALERT: " + alertTitle);
                    item.setMessage(alertMessage);
                    item.setRelatedId(alertId);
                    item.setSeverity("EMERGENCY");
                    item.setCreatedAt(ModelNormalizers.utcNowIso());
                    item.setIsRead(false);
                    return item;
                })
                .toList();
        notificationRepository.saveAll(notifications);
    }

    public List<NotificationItem> getUserNotifications(String userId) {
        return notificationRepository.findAll().stream()
                .filter(item -> userId.equals(item.getUserId()))
                .sorted((left, right) -> {
                    String leftCreated = left.getCreatedAt();
                    String rightCreated = right.getCreatedAt();
                    if (leftCreated == null) return rightCreated == null ? 0 : 1;
                    if (rightCreated == null) return -1;
                    return rightCreated.compareTo(leftCreated);
                })
                .toList();
    }

    public boolean markAsRead(String notificationId, String userId) {
        NotificationItem item = notificationRepository.findById(notificationId).orElse(null);
        if (item == null || !userId.equals(item.getUserId())) {
            return false;
        }
        item.setIsRead(true);
        notificationRepository.save(item);
        return true;
    }

    public void markAllAsRead(String userId) {
        List<NotificationItem> unread = notificationRepository.findAll().stream()
                .filter(item -> userId.equals(item.getUserId()))
                .filter(item -> !Boolean.TRUE.equals(item.getIsRead()))
                .toList();
        unread.forEach(item -> item.setIsRead(true));
        notificationRepository.saveAll(unread);
    }

    private NotificationItem create(
            String userId, String type, String title, String message, String severity, String relatedId) {
        NotificationItem item = new NotificationItem();
        item.setId("notif-" + System.currentTimeMillis() + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 4));
        item.setUserId(userId);
        item.setType(type);
        item.setTitle(title);
        item.setMessage(message);
        item.setSeverity(severity);
        item.setRelatedId(relatedId);
        item.setCreatedAt(ModelNormalizers.utcNowIso());
        item.setIsRead(false);
        return notificationRepository.save(item);
    }
}
