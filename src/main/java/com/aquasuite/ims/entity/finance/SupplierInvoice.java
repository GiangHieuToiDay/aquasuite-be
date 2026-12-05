package com.aquasuite.ims.entity.finance;

import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(
        name = "supplier_invoices",
        indexes = {
                @Index(name = "idx_supplier_invoices_supplier_id", columnList = "supplier_id"),
                @Index(name = "idx_supplier_invoices_po_id", columnList = "purchase_order_id"),
                @Index(name = "idx_supplier_invoices_due_payment", columnList = "due_date, payment_status, status"),
                @Index(name = "idx_supplier_invoices_matching", columnList = "matching_status, status")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierInvoice {

    @Id
    @Column(name = "supplier_invoice_id", nullable = false, updatable = false)
    private UUID supplierInvoiceId;

    @Column(name = "system_invoice_code", nullable = false, unique = true, length = 60)
    private String systemInvoiceCode;

    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Column(name = "purchase_order_id")
    private UUID purchaseOrderId;

    @Column(name = "supplier_invoice_no", nullable = false, length = 100)
    private String supplierInvoiceNo;

    @Column(name = "invoice_symbol", length = 30)
    private String invoiceSymbol;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "goods_subtotal", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal goodsSubtotal = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal vatAmount = BigDecimal.ZERO;

    @Column(name = "landed_cost_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal landedCostAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "paid_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "matching_status", nullable = false, length = 32)
    @Builder.Default
    private ThreeWayMatchStatus matchingStatus = ThreeWayMatchStatus.PENDING_REVIEW;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "matching_summary", columnDefinition = "jsonb")
    private Map<String, Object> matchingSummary;

    @Column(name = "discrepancy_approved", nullable = false)
    @Builder.Default
    private Boolean discrepancyApproved = false;

    @Column(name = "discrepancy_approval_note", columnDefinition = "TEXT")
    private String discrepancyApprovalNote;

    @Column(name = "discrepancy_approved_by")
    private UUID discrepancyApprovedBy;

    @Column(name = "discrepancy_approved_at")
    private OffsetDateTime discrepancyApprovedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 32)
    @Builder.Default
    private SupplierInvoicePaymentStatus paymentStatus = SupplierInvoicePaymentStatus.UNPAID;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private SupplierInvoiceStatus status = SupplierInvoiceStatus.CONFIRMED;

    @Column(name = "attachment_url", columnDefinition = "TEXT")
    private String attachmentUrl;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Integer version = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Transient
    public BigDecimal getRemainingAmount() {
        BigDecimal total = totalAmount != null ? totalAmount : BigDecimal.ZERO;
        BigDecimal paid = paidAmount != null ? paidAmount : BigDecimal.ZERO;
        return total.subtract(paid).max(BigDecimal.ZERO);
    }

    @PrePersist
    public void prePersist() {
        if (supplierInvoiceId == null) supplierInvoiceId = UUID.randomUUID();
        if (goodsSubtotal == null) goodsSubtotal = BigDecimal.ZERO;
        if (discountAmount == null) discountAmount = BigDecimal.ZERO;
        if (vatAmount == null) vatAmount = BigDecimal.ZERO;
        if (landedCostAmount == null) landedCostAmount = BigDecimal.ZERO;
        if (totalAmount == null) totalAmount = BigDecimal.ZERO;
        if (paidAmount == null) paidAmount = BigDecimal.ZERO;
        if (matchingStatus == null) matchingStatus = ThreeWayMatchStatus.PENDING_REVIEW;
        if (discrepancyApproved == null) discrepancyApproved = false;
        if (paymentStatus == null) paymentStatus = SupplierInvoicePaymentStatus.UNPAID;
        if (status == null) status = SupplierInvoiceStatus.CONFIRMED;
        if (version == null) version = 0;
        OffsetDateTime now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
