package com.aquasuite.ims.entity.purchasing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "supplier_contract_items", schema = "public")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierContractItem {

    @Id
    @Column(name = "supplier_contract_item_id", nullable = false, updatable = false)
    private UUID supplierContractItemId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_contract_id", nullable = false)
    private SupplierContract supplierContract;

    /** Tham chiếu scalar sang product_variants.variant_id */
    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "supplier_item_code", length = 100)
    private String supplierItemCode;

    @Column(name = "supplier_item_name", length = 255)
    private String supplierItemName;

    @Column(name = "uom", nullable = false, length = 50)
    private String uom;

    @Column(name = "conversion_factor", nullable = false, precision = 12, scale = 4)
    @Builder.Default
    private BigDecimal conversionFactor = BigDecimal.ONE;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "contract_qty", precision = 12, scale = 2)
    private BigDecimal contractQty;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private Integer sortOrder = 0;

    @PrePersist
    protected void onCreate() {
        if (this.supplierContractItemId == null) {
            this.supplierContractItemId = UUID.randomUUID();
        }
        if (this.conversionFactor == null) {
            this.conversionFactor = BigDecimal.ONE;
        }
        if (this.sortOrder == null) {
            this.sortOrder = 0;
        }
    }
}
