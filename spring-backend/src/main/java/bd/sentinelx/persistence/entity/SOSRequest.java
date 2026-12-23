package bd.sentinelx.persistence.entity;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.util.Locale;
import bd.sentinelx.persistence.model.ModelNormalizers;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "sos_requests")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class SOSRequest {

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "citizenId", length = 64, nullable = false)
    private String citizenId;
    @Column(name = "citizenName", length = 128, nullable = false)
    private String citizenName;
    @Column(name = "citizenPhone", length = 32, nullable = false)
    private String citizenPhone;
    @Column(name = "citizenNID", length = 32, nullable = false)
    private String citizenNID;
    @Column(name = "locationName", length = 256, nullable = false)
    private String locationName;
    @Column(name = "latitude", nullable = false)
    private Double latitude = 23.8103;
    @Column(name = "longitude", nullable = false)
    private Double longitude = 90.4125;
    @Column(name = "status", length = 32, nullable = false)
    private String status = "SOS_SENT";
    @Column(name = "createdAt", length = 64)
    private String createdAt;
    @Column(name = "respondedAt", length = 64)
    private String respondedAt;

    @JsonIgnore
    @Column(name = "assignedStation", length = 128)
    private String assignedStation;
    @JsonIgnore
    @Column(name = "assignedUnit", length = 128)
    private String assignedUnit;
    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @JsonProperty("assignedStation")
    public String getAssignedStation() {
        if (assignedStation != null && !assignedStation.isBlank()) {
            return assignedStation;
        }
        String location = locationName == null ? "" : locationName.toLowerCase(Locale.ROOT);
        if (location.contains("dhanmondi")) return "Dhanmondi Police Station, Dhaka";
        if (location.contains("gulshan")) return "Gulshan Police Station, Dhaka";
        if (location.contains("uttara")) return "Uttara Police Station, Dhaka";
        if (location.contains("mirpur")) return "Mirpur Police Station, Dhaka";
        if (location.contains("banani")) return "Banani Police Station, Dhaka";
        if (location.contains("mohammadpur")) return "Mohammadpur Police Station, Dhaka";
        if (location.contains("agrabad") || location.contains("kotwali")) {
            return "Agrabad / Kotwali, Chattogram";
        }
        return location.isBlank() ? null : "Central Command HQ, Dhaka";
    }

    @JsonIgnore
    public String getStoredAssignedStation() {
        return assignedStation;
    }

    @JsonProperty("assignedUnit")
    public String getAssignedUnit() {
        return assignedUnit == null || assignedUnit.isEmpty()
                ? "Patrol Unit Dispatched"
                : assignedUnit;
    }

    @PrePersist
    void applyModelDefaults() {
        if (createdAt == null) {
            createdAt = ModelNormalizers.utcNowIso();
        }
    }
}
