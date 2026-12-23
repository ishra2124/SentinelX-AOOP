package bd.sentinelx.persistence.entity;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import bd.sentinelx.persistence.model.ModelNormalizers;

@Entity
@Table(name = "case_messages")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class CaseMessage {

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "caseId", length = 64, nullable = false)
    private String caseId;
    @Column(name = "caseType", length = 32, nullable = false)
    private String caseType = "CRIME";
    @Column(name = "senderId", length = 64, nullable = false)
    private String senderId;
    @Column(name = "senderName", length = 128, nullable = false)
    private String senderName;
    @Column(name = "senderRole", length = 32, nullable = false)
    private String senderRole;
    @Column(name = "senderBadge", length = 64)
    private String senderBadge;
    @Column(name = "message", columnDefinition = "text", nullable = false)
    private String message;
    @Column(name = "attachmentUrl", columnDefinition = "text")
    private String attachmentUrl;
    @Column(name = "attachmentName", length = 256)
    private String attachmentName;
    @Column(name = "attachmentType", length = 64)
    private String attachmentType;
    @Column(name = "isOfficialNotice")
    private Boolean isOfficialNotice = false;
    @Column(name = "timestamp", length = 64)
    private String timestamp;

    @PrePersist
    void applyModelDefaults() {
        if (timestamp == null) {
            timestamp = ModelNormalizers.utcNowIso();
        }
    }
}
