package com.aquasuite.ims.entity.purchasing;

import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "supplier_quotations", schema = "public")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierQuotation {

    @Id
    @Column(name = "supplier_quotation_id", nullable = false, updatable = false)
    private UUID supplierQuotationId;

    @Column(name = "quotation_code", nullable = false, unique = true, length = 100)
    private String quotationCode;

    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Column(name = "rfq_id")
    private UUID rfqId;

    @Column(name = "supplier_quote_no", length = 100)
    private String supplierQuoteNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private SupplierQuotationStatus status = SupplierQuotationStatus.DRAFT;

    @Column(name = "quotation_date", nullable = false)
    private LocalDate quotationDate;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "currency", nullable = false, length = 10)
    @Builder.Default
    private String currency = "VND";

    @Column(name = "price_includes_vat", nullable = false)
    @Builder.Default
    private boolean priceIncludesVat = false;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "payment_terms", columnDefinition = "TEXT")
    private String paymentTerms;

    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    @Column(name = "delivery_terms", columnDefinition = "TEXT")
    private String deliveryTerms;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    @Column(name = "accepted_by")
    private UUID acceptedBy;

    @Column(name = "accepted_at")
    private OffsetDateTime acceptedAt;

    @Column(name = "archived_by")
    private UUID archivedBy;

    @Column(name = "archived_at")
    private OffsetDateTime archivedAt;

    @Column(name = "archive_reason", columnDefinition = "TEXT")
    private String archiveReason;

    @Column(name = "cloned_from_id")
    private UUID clonedFromId;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Integer version = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @OneToMany(mappedBy = "supplierQuotation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<SupplierQuotationItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "supplierQuotation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("uploadedAt ASC")
    @Builder.Default
    private List<SupplierQuotationAttachment> attachments = new ArrayList<>();

    public void addItem(SupplierQuotationItem item) {
        items.add(item);
        item.setSupplierQuotation(this);
    }

    public void clearItems() {
        items.forEach(item -> item.setSupplierQuotation(null));
        items.clear();
    }

    public void addAttachment(SupplierQuotationAttachment attachment) {
        attachments.add(attachment);
        attachment.setSupplierQuotation(this);
    }

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (this.supplierQuotationId == null) {
            this.supplierQuotationId = UUID.randomUUID();
        }
        if (this.status == null) {
            this.status = SupplierQuotationStatus.DRAFT;
        }
        if (this.currency == null || this.currency.isBlank()) {
            this.currency = "VND";
        }
        if (this.quotationDate == null) {
            this.quotationDate = LocalDate.now();
        }
        if (this.version == null) {
            this.version = 0;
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
