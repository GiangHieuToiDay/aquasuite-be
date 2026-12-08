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
@Table(name = "supplier_quotation_items", schema = "public")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierQuotationItem {

    @Id
    @Column(name = "supplier_quotation_item_id", nullable = false, updatable = false)
    private UUID supplierQuotationItemId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_quotation_id", nullable = false)
    private SupplierQuotation supplierQuotation;

    @Column(name = "rfq_item_id")
    private UUID rfqItemId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "supplier_item_code", length = 100)
    private String supplierItemCode;

    @Column(name = "supplier_item_name", nullable = false, length = 255)
    private String supplierItemName;

    @Column(name = "uom", nullable = false, length = 50)
    private String uom;

    @Column(name = "conversion_factor", nullable = false, precision = 12, scale = 4)
    @Builder.Default
    private BigDecimal conversionFactor = BigDecimal.ONE;

    @Column(name = "min_qty", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal minQty = BigDecimal.ONE;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private Integer sortOrder = 0;

    @PrePersist
    protected void onCreate() {
        if (this.supplierQuotationItemId == null) {
            this.supplierQuotationItemId = UUID.randomUUID();
        }
        if (this.conversionFactor == null) {
            this.conversionFactor = BigDecimal.ONE;
        }
        if (this.minQty == null) {
            this.minQty = BigDecimal.ONE;
        }
        if (this.sortOrder == null) {
            this.sortOrder = 0;
        }
    }
}
