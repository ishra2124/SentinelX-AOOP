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
@Table(name = "audit_logs")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class AuditLog {

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "timestamp", length = 64)
    private String timestamp;
    @Column(name = "userId", length = 64, nullable = false)
    private String userId;
    @Column(name = "userName", length = 128, nullable = false)
    private String userName;
    @Column(name = "userRole", length = 32, nullable = false)
    private String userRole;
    @Column(name = "action", length = 128, nullable = false)
    private String action;
    @Column(name = "resource", length = 256, nullable = false)
    private String resource;
    @Column(name = "resourceId", length = 64)
    private String resourceId;
    @Column(name = "ipAddress", length = 64)
    private String ipAddress = "127.0.0.1";
    @Column(name = "status", length = 32)
    private String status = "SUCCESS";
    @Column(name = "details", columnDefinition = "text", nullable = false)
    private String details;

    @PrePersist
    void applyModelDefaults() {
        if (timestamp == null) {
            timestamp = ModelNormalizers.utcNowIso();
        }
        if (ipAddress == null) {
            ipAddress = "127.0.0.1";
        }
        if (status == null) {
            status = "SUCCESS";
        }
    }
}
