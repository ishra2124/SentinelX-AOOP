package bd.sentinelx.persistence.entity;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import bd.sentinelx.persistence.model.ModelNormalizers;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class NotificationItem {

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "userId", length = 64, nullable = false)
    private String userId;
    @Column(name = "type", length = 64, nullable = false)
    private String type;
    @Column(name = "title", length = 256, nullable = false)
    private String title;
    @Column(name = "message", columnDefinition = "text", nullable = false)
    private String message;
    @Column(name = "relatedId", length = 64)
    private String relatedId;
    @Column(name = "severity", length = 32)
    private String severity = "INFO";
    @Column(name = "createdAt", length = 64)
    private String createdAt;
    @Column(name = "isRead")
    private Boolean isRead = false;

    @PrePersist
    void applyModelDefaults() {
        if (createdAt == null) {
            createdAt = ModelNormalizers.utcNowIso();
        }
    }
}
