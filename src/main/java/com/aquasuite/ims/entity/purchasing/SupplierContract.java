package com.aquasuite.ims.entity.purchasing;

import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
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
@Table(name = "supplier_contracts", schema = "public")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierContract {

    @Id
    @Column(name = "supplier_contract_id", nullable = false, updatable = false)
    private UUID supplierContractId;

    @Column(name = "contract_code", nullable = false, unique = true, length = 100)
    private String contractCode;

    @Column(name = "contract_no", length = 100)
    private String contractNo;

    /** Tham chiếu scalar sang suppliers.supplier_id */
    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private SupplierContractStatus status = SupplierContractStatus.DRAFT;

    @Column(name = "signed_date")
    private LocalDate signedDate;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to", nullable = false)
    private LocalDate effectiveTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "commitment_type", nullable = false, length = 32)
    @Builder.Default
    private ContractCommitmentType commitmentType = ContractCommitmentType.NONE;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false, length = 32)
    @Builder.Default
    private ContractPaymentType paymentType = ContractPaymentType.NET_DAYS;

    @Column(name = "payment_days")
    private Integer paymentDays;

    @Column(name = "payment_due_date")
    private LocalDate paymentDueDate;

    @Column(name = "payment_note", columnDefinition = "TEXT")
    private String paymentNote;

    @Column(name = "currency", nullable = false, length = 10)
    @Builder.Default
    private String currency = "VND";

    @Column(name = "price_includes_vat", nullable = false)
    @Builder.Default
    private boolean priceIncludesVat = false;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "max_total_amount", precision = 15, scale = 2)
    private BigDecimal maxTotalAmount;

    @Column(name = "delivery_terms", columnDefinition = "TEXT")
    private String deliveryTerms;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    /** Tham chiếu truy vết tùy chọn sang supplier_quotations.supplier_quotation_id */
    @Column(name = "source_quotation_id")
    private UUID sourceQuotationId;

    @Column(name = "previous_contract_id")
    private UUID previousContractId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    @Column(name = "terminated_by")
    private UUID terminatedBy;

    @Column(name = "terminated_at")
    private OffsetDateTime terminatedAt;

    @Column(name = "terminate_reason", columnDefinition = "TEXT")
    private String terminateReason;

    @Column(name = "archived_by")
    private UUID archivedBy;

    @Column(name = "archived_at")
    private OffsetDateTime archivedAt;

    @Column(name = "archive_reason", columnDefinition = "TEXT")
    private String archiveReason;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Integer version = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @OneToMany(mappedBy = "supplierContract", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<SupplierContractItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "supplierContract", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("uploadedAt ASC")
    @Builder.Default
    private List<SupplierContractAttachment> attachments = new ArrayList<>();

    public void addItem(SupplierContractItem item) {
        items.add(item);
        item.setSupplierContract(this);
    }

    public void addAttachment(SupplierContractAttachment attachment) {
        attachments.add(attachment);
        attachment.setSupplierContract(this);
    }

    @PrePersist
    protected void onCreate() {
        if (this.supplierContractId == null) {
            this.supplierContractId = UUID.randomUUID();
        }
        OffsetDateTime now = OffsetDateTime.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
        if (this.status == null) {
            this.status = SupplierContractStatus.DRAFT;
        }
        if (this.commitmentType == null) {
            this.commitmentType = ContractCommitmentType.NONE;
        }
        if (this.paymentType == null) {
            this.paymentType = ContractPaymentType.NET_DAYS;
        }
        if (this.currency == null || this.currency.isBlank()) {
            this.currency = "VND";
        }
        if (this.version == null) {
            this.version = 0;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }
}
