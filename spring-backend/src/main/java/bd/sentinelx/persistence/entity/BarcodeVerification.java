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
@Table(name = "barcode_registry")
@Getter
@Setter
@NoArgsConstructor
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE, isGetterVisibility = Visibility.NONE)
public class BarcodeVerification {

    @Id
    @Column(name = "barcode", length = 64)
    private String barcode;
    @Column(name = "productName", length = 256, nullable = false)
    private String productName;
    @Column(name = "companyName", length = 256, nullable = false)
    private String companyName;
    @Column(name = "bstiStandard", length = 128, nullable = false)
    private String bstiStandard;
    @Column(name = "mrp", nullable = false)
    private Double mrp;
    @Column(name = "isRegistered")
    private Boolean isRegistered = true;
    @Column(name = "status", length = 32)
    private String status = "AUTHENTIC";
}
