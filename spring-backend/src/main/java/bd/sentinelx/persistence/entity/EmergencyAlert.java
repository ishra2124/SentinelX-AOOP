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
@Table(name = "emergency_alerts")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class EmergencyAlert {

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "alertCode", length = 64, nullable = false)
    private String alertCode;
    @Column(name = "emergencyType", length = 64, nullable = false)
    private String emergencyType;
    @Column(name = "title", length = 256, nullable = false)
    private String title;
    @Column(name = "message", columnDefinition = "text", nullable = false)
    private String message;
    @Column(name = "affectedArea", length = 256, nullable = false)
    private String affectedArea;
    @Column(name = "district", length = 64, nullable = false)
    private String district;
    @Column(name = "latitude", nullable = false)
    private Double latitude = 23.8103;
    @Column(name = "longitude", nullable = false)
    private Double longitude = 90.4125;
    @Column(name = "radiusKm", nullable = false)
    private Double radiusKm = 5.0;
    @Column(name = "severity", length = 32, nullable = false)
    private String severity = "HIGH";
    @Column(name = "issuedByOfficerId", length = 64, nullable = false)
    private String issuedByOfficerId;
    @Column(name = "issuedByOfficerName", length = 128, nullable = false)
    private String issuedByOfficerName;
    @Column(name = "issuedByStation", length = 128, nullable = false)
    private String issuedByStation;
    @Column(name = "startTime", length = 64)
    private String startTime;
    @Column(name = "expirationTime", length = 64, nullable = false)
    private String expirationTime;
    @Column(name = "isActive")
    private Boolean isActive = true;
    @Column(name = "createdAt", length = 64)
    private String createdAt;

    @PrePersist
    void applyModelDefaults() {
        String now = ModelNormalizers.utcNowIso();
        if (startTime == null) {
            startTime = now;
        }
        if (createdAt == null) {
            createdAt = now;
        }
    }
}
