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
import bd.sentinelx.persistence.model.ModelNormalizers;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class User {

    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(name = "nidNumber", length = 32, nullable = false, unique = true)
    private String nidNumber;

    @Column(name = "fullName", length = 128, nullable = false)
    private String fullName;

    @Column(name = "email", length = 128, nullable = false, unique = true)
    private String email;

    @Column(name = "phone", length = 32, nullable = false, unique = true)
    private String phone;

    @Column(name = "role", length = 32, nullable = false)
    private String role = "CITIZEN";

    @Column(name = "badgeNumber", length = 64)
    private String badgeNumber;

    @Column(name = "designation", length = 128)
    private String designation;

    @Column(name = "department", length = 128)
    private String department;

    @Column(name = "assignedDistrict", length = 64)
    private String assignedDistrict;

    @Column(name = "stationOrThana", length = 128, nullable = false)
    private String stationOrThana;

    @Column(name = "isNIDVerified")
    @JsonProperty("isNIDVerified")
    private boolean nidVerified = false;

    @Column(name = "isEmailVerified")
    @JsonProperty("isEmailVerified")
    private boolean emailVerified = false;

    @Column(name = "mustChangePassword")
    private boolean mustChangePassword = false;

    @JsonIgnore
    @Column(name = "emailVerificationCode", length = 64)
    private String emailVerificationCode;

    @JsonIgnore
    @Column(name = "emailVerificationExpiresAt", length = 64)
    private String emailVerificationExpiresAt;

    @JsonIgnore
    @Column(name = "passwordHash", length = 256, nullable = false)
    private String passwordHash;

    @Column(name = "createdAt", length = 64)
    private String createdAt;

    @PrePersist
    void applyModelDefaults() {
        if (createdAt == null) {
            createdAt = ModelNormalizers.utcNowIso();
        }
    }
}
