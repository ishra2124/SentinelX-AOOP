package bd.sentinelx.persistence.entity;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.io.IOException;
import bd.sentinelx.persistence.model.ModelNormalizers;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "crime_reports")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class CrimeReport {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "caseId", length = 64, nullable = false)
    private String caseId;
    @Column(name = "reporterId", length = 64, nullable = false)
    private String reporterId;
    @Column(name = "reporterName", length = 128, nullable = false)
    private String reporterName;
    @Column(name = "reporterPhone", length = 32, nullable = false)
    private String reporterPhone;
    @Column(name = "reporterNID", length = 32, nullable = false)
    private String reporterNID;
    @Column(name = "requestConfidentiality", nullable = false)
    private Boolean requestConfidentiality = false;
    @Column(name = "crimeType", length = 64, nullable = false)
    private String crimeType;
    @Column(name = "title", length = 256, nullable = false)
    private String title;
    @Column(name = "description", columnDefinition = "text", nullable = false)
    private String description;
    @Column(name = "locationName", length = 256, nullable = false)
    private String locationName;
    @Column(name = "district", length = 64, nullable = false)
    private String district;
    @Column(name = "thana", length = 64, nullable = false)
    private String thana;
    @Column(name = "latitude", nullable = false)
    private Double latitude = 23.8103;
    @Column(name = "longitude", nullable = false)
    private Double longitude = 90.4125;
    @Column(name = "occurredAt", length = 64, nullable = false)
    private String occurredAt;
    @Column(name = "submittedAt", length = 64)
    private String submittedAt;
    @Column(name = "severity", length = 32, nullable = false)
    private String severity = "MEDIUM";
    @Column(name = "status", length = 32, nullable = false)
    private String status = "SUBMITTED";
    @Column(name = "workflowQueue", length = 32, nullable = false)
    private String workflowQueue = "INTAKE";

    @JsonIgnore
    @Column(name = "evidenceJson", columnDefinition = "text")
    private String evidenceJson = "[]";
    @Column(name = "verificationNotes", columnDefinition = "text")
    private String verificationNotes;
    @Column(name = "verifiedByOfficerId", length = 64)
    private String verifiedByOfficerId;
    @Column(name = "assignedOfficerId", length = 64)
    private String assignedOfficerId;
    @Column(name = "assignedOfficerName", length = 128)
    private String assignedOfficerName;
    @Column(name = "assignedOfficerBadge", length = 64)
    private String assignedOfficerBadge;
    @Column(name = "assignedOfficerStation", length = 128)
    private String assignedOfficerStation;

    @JsonIgnore
    @Column(name = "investigationUpdatesJson", columnDefinition = "text")
    private String investigationUpdatesJson = "[]";

    @JsonProperty("evidence")
    public JsonNode getEvidence() {
        return readJsonArray(evidenceJson);
    }

    @JsonProperty("evidence")
    public void setEvidence(JsonNode evidence) {
        evidenceJson = writeJson(evidence);
    }

    @JsonProperty("investigationUpdates")
    public JsonNode getInvestigationUpdates() {
        return readJsonArray(investigationUpdatesJson);
    }

    @JsonProperty("investigationUpdates")
    public void setInvestigationUpdates(JsonNode updates) {
        investigationUpdatesJson = writeJson(updates);
    }

    @PrePersist
    void applyModelDefaults() {
        if (submittedAt == null) {
            submittedAt = ModelNormalizers.utcNowIso();
        }
        if (evidenceJson == null) {
            evidenceJson = "[]";
        }
        if (investigationUpdatesJson == null) {
            investigationUpdatesJson = "[]";
        }
    }

    private static JsonNode readJsonArray(String value) {
        try {
            JsonNode parsed = JSON.readTree(value == null || value.isBlank() ? "[]" : value);
            return parsed == null ? JsonNodeFactory.instance.arrayNode() : parsed;
        } catch (IOException exception) {
            return JsonNodeFactory.instance.arrayNode();
        }
    }

    private static String writeJson(JsonNode value) {
        try {
            return JSON.writeValueAsString(value == null ? JsonNodeFactory.instance.arrayNode() : value);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to serialize crime report JSON field.", exception);
        }
    }
}
