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
@Table(name = "consumer_complaints")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class ConsumerComplaint {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "trackingNumber", length = 64, nullable = false, unique = true)
    private String trackingNumber;
    @Column(name = "complainantId", length = 64, nullable = false)
    private String complainantId;
    @Column(name = "complainantName", length = 128, nullable = false)
    private String complainantName;
    @Column(name = "complainantPhone", length = 32, nullable = false)
    private String complainantPhone;
    @Column(name = "shopName", length = 256, nullable = false)
    private String shopName;
    @Column(name = "shopAddress", length = 256, nullable = false)
    private String shopAddress;
    @Column(name = "shopDistrict", length = 64, nullable = false)
    private String shopDistrict;
    @Column(name = "shopThana", length = 64, nullable = false)
    private String shopThana;
    @Column(name = "tradeLicenseOrBIN", length = 64)
    private String tradeLicenseOrBIN;
    @Column(name = "productName", length = 256, nullable = false)
    private String productName;
    @Column(name = "brandName", length = 128)
    private String brandName;
    @Column(name = "barcode", length = 64)
    private String barcode;
    @Column(name = "batchNumber", length = 64)
    private String batchNumber;
    @Column(name = "issueType", length = 64, nullable = false)
    private String issueType;
    @Column(name = "pricePaid")
    private Double pricePaid;
    @Column(name = "mrp")
    private Double mrp;
    @Column(name = "description", columnDefinition = "text", nullable = false)
    private String description;
    @Column(name = "submittedAt", length = 64)
    private String submittedAt;
    @Column(name = "status", length = 32, nullable = false)
    private String status = "SUBMITTED";
    @Column(name = "workflowQueue", length = 32, nullable = false)
    private String workflowQueue = "INTAKE";

    @JsonIgnore
    @Column(name = "evidenceJson", columnDefinition = "text")
    private String evidenceJson = "[]";
    @Column(name = "inspectorNotes", columnDefinition = "text")
    private String inspectorNotes;
    @Column(name = "investigationSummary", columnDefinition = "text")
    private String investigationSummary;
    @Column(name = "finalFinding", columnDefinition = "text")
    private String finalFinding;
    @Column(name = "fineAmount")
    private Double fineAmount;
    @Column(name = "rewardAmount")
    private Double rewardAmount;
    @Column(name = "rewardStatus", length = 32)
    private String rewardStatus;
    @Column(name = "paymentReference", length = 128)
    private String paymentReference;
    @Column(name = "rewardPaidAt", length = 64)
    private String rewardPaidAt;
    @Column(name = "penaltyImposed", columnDefinition = "text")
    private String penaltyImposed;
    @Column(name = "assignedOfficerName", length = 128)
    private String assignedOfficerName;
    @Column(name = "assignedOfficerId", length = 64)
    private String assignedOfficerId;
    @Column(name = "pendingOfficerName", length = 128)
    private String pendingOfficerName;
    @Column(name = "pendingOfficerId", length = 64)
    private String pendingOfficerId;

    @JsonIgnore
    @Column(name = "timelineJson", columnDefinition = "text")
    private String timelineJson = "[]";

    @JsonProperty("evidence")
    public JsonNode getEvidence() {
        return readJsonArray(evidenceJson);
    }

    @JsonProperty("evidence")
    public void setEvidence(JsonNode evidence) {
        evidenceJson = writeJson(evidence);
    }

    @JsonProperty("timeline")
    public JsonNode getTimeline() {
        return readJsonArray(timelineJson);
    }

    @JsonProperty("timeline")
    public void setTimeline(JsonNode timeline) {
        timelineJson = writeJson(timeline);
    }

    @PrePersist
    void applyModelDefaults() {
        if (submittedAt == null) {
            submittedAt = ModelNormalizers.utcNowIso();
        }
        if (evidenceJson == null) {
            evidenceJson = "[]";
        }
        if (timelineJson == null) {
            timelineJson = "[]";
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
            throw new IllegalArgumentException("Unable to serialize consumer complaint JSON field.", exception);
        }
    }
}
