package com.aquasuite.ims.entity.purchasing;

import com.aquasuite.ims.enums.purchasing.ContractAmendmentField;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "supplier_contract_amendments", schema = "public")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierContractAmendment {

    @Id
    @Column(name = "amendment_id", nullable = false, updatable = false)
    private UUID amendmentId;

    @Column(name = "supplier_contract_id", nullable = false)
    private UUID supplierContractId;

    @Column(name = "supplier_contract_item_id")
    private UUID supplierContractItemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "field_name", nullable = false, length = 64)
    private ContractAmendmentField fieldName;

    @Column(name = "old_value", columnDefinition = "TEXT")
    private String oldValue;

    @Column(name = "new_value", columnDefinition = "TEXT")
    private String newValue;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.amendmentId == null) {
            this.amendmentId = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now();
        }
    }
}
