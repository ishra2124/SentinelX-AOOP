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
@Table(name = "operational_directives")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class OperationalDirective {

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "directiveCode", length = 64, unique = true)
    private String directiveCode;
    @Column(name = "targetDistrict", length = 128, nullable = false)
    private String targetDistrict;
    @Column(name = "targetThana", length = 128, nullable = false)
    private String targetThana;
    @Column(name = "threatLevel", length = 32, nullable = false)
    private String threatLevel = "HIGH";
    @Column(name = "primaryRiskCrimeType", length = 64, nullable = false)
    private String primaryRiskCrimeType;
    @Column(name = "timeWindow", length = 128)
    private String timeWindow;
    @Column(name = "patrolStrategy", columnDefinition = "text", nullable = false)
    private String patrolStrategy;
    @Column(name = "recommendedUnits")
    private Integer recommendedUnits = 2;
    @Column(name = "status", length = 32)
    private String status = "ACTIVE";
    @Column(name = "acknowledgedBy", length = 128)
    private String acknowledgedBy;
    @Column(name = "acknowledgedAt", length = 64)
    private String acknowledgedAt;
    @Column(name = "latitude")
    private Double latitude;
    @Column(name = "longitude")
    private Double longitude;
    @Column(name = "radiusMeters")
    private Integer radiusMeters = 650;
    @Column(name = "issuedBy", length = 128)
    private String issuedBy = "National Command HQ";
    @Column(name = "createdAt", length = 64)
    private String createdAt;

    @PrePersist
    void applyModelDefaults() {
        if (createdAt == null) {
            createdAt = ModelNormalizers.utcNowIso();
        }
    }
}
