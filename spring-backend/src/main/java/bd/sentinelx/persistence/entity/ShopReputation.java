package bd.sentinelx.persistence.entity;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "shops")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class ShopReputation {

    @Id
    @Column(name = "id", length = 64)
    private String id;
    @Column(name = "shopName", length = 256, nullable = false)
    private String shopName;
    @Column(name = "tradeLicenseOrBIN", length = 64, nullable = false, unique = true)
    private String tradeLicenseOrBIN;
    @Column(name = "address", length = 256, nullable = false)
    private String address;
    @Column(name = "district", length = 64, nullable = false)
    private String district;
    @Column(name = "thana", length = 64, nullable = false)
    private String thana;
    @Column(name = "category", length = 128, nullable = false)
    private String category;
    @Column(name = "trustScore")
    private Double trustScore = 4.5;
    @Column(name = "totalComplaints")
    private Integer totalComplaints = 0;
    @Column(name = "resolvedComplaints")
    private Integer resolvedComplaints = 0;
    @Column(name = "verifiedFinesCount")
    private Integer verifiedFinesCount = 0;
    @Column(name = "lastInspectedAt", length = 64)
    private String lastInspectedAt;
    @Column(name = "complianceStatus", length = 32)
    private String complianceStatus = "GOOD";
}
