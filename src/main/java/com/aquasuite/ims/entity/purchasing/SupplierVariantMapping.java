package com.aquasuite.ims.entity.purchasing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "supplier_variant_mappings", schema = "public")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierVariantMapping {

    @Id
    @Column(name = "mapping_id", nullable = false, updatable = false)
    private UUID mappingId;

    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "supplier_item_code", nullable = false, length = 100)
    private String supplierItemCode;

    @Column(name = "supplier_item_name", length = 255)
    private String supplierItemName;

    @Column(name = "supplier_uom", length = 50)
    private String supplierUom;

    @Column(name = "conversion_factor", nullable = false, precision = 12, scale = 4)
    @Builder.Default
    private BigDecimal conversionFactor = BigDecimal.ONE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (this.mappingId == null) {
            this.mappingId = UUID.randomUUID();
        }
        if (this.conversionFactor == null) {
            this.conversionFactor = BigDecimal.ONE;
        }
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }
}
