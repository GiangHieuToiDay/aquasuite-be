package com.aquasuite.ims.entity.finance;

import com.aquasuite.ims.enums.finance.LineMatchStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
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
@Table(
        name = "supplier_invoice_items",
        indexes = {
                @Index(name = "idx_supplier_invoice_items_invoice", columnList = "supplier_invoice_id"),
                @Index(name = "idx_supplier_invoice_items_variant", columnList = "variant_id")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierInvoiceItem {

    @Id
    @Column(name = "supplier_invoice_item_id", nullable = false, updatable = false)
    private UUID supplierInvoiceItemId;

    @Column(name = "supplier_invoice_id", nullable = false, updatable = false)
    private UUID supplierInvoiceId;

    @Column(name = "purchase_order_item_id")
    private UUID purchaseOrderItemId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "sku", length = 100)
    private String sku;

    @Column(name = "item_name", nullable = false, length = 255)
    private String itemName;

    @Column(name = "unit", nullable = false, length = 50)
    private String unit;

    @Column(name = "po_qty_snapshot", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal poQtySnapshot = BigDecimal.ZERO;

    @Column(name = "grn_qty_snapshot", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal grnQtySnapshot = BigDecimal.ZERO;

    @Column(name = "invoiced_qty", nullable = false, precision = 12, scale = 2)
    private BigDecimal invoicedQty;

    @Column(name = "po_unit_cost_snapshot", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal poUnitCostSnapshot = BigDecimal.ZERO;

    @Column(name = "invoiced_unit_cost", nullable = false, precision = 15, scale = 2)
    private BigDecimal invoicedUnitCost;

    @Column(name = "discount_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal vatRate = BigDecimal.ZERO;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal vatAmount = BigDecimal.ZERO;

    @Column(name = "allocated_landed_cost", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal allocatedLandedCost = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal lineTotal;

    @Enumerated(EnumType.STRING)
    @Column(name = "line_match_status", nullable = false, length = 32)
    @Builder.Default
    private LineMatchStatus lineMatchStatus = LineMatchStatus.MATCHED;

    @Column(name = "match_note", columnDefinition = "TEXT")
    private String matchNote;

    @PrePersist
    public void prePersist() {
        if (supplierInvoiceItemId == null) supplierInvoiceItemId = UUID.randomUUID();
        if (poQtySnapshot == null) poQtySnapshot = BigDecimal.ZERO;
        if (grnQtySnapshot == null) grnQtySnapshot = BigDecimal.ZERO;
        if (poUnitCostSnapshot == null) poUnitCostSnapshot = BigDecimal.ZERO;
        if (discountAmount == null) discountAmount = BigDecimal.ZERO;
        if (vatRate == null) vatRate = BigDecimal.ZERO;
        if (vatAmount == null) vatAmount = BigDecimal.ZERO;
        if (allocatedLandedCost == null) allocatedLandedCost = BigDecimal.ZERO;
        if (lineMatchStatus == null) lineMatchStatus = LineMatchStatus.MATCHED;
    }
}
