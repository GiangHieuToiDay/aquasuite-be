package com.aquasuite.ims.entity.sales;

import com.aquasuite.ims.enums.sales.EInvoiceActionType;
import com.aquasuite.ims.enums.sales.EInvoiceErrorCategory;
import com.aquasuite.ims.enums.sales.TaxAuthorityNoticeStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "einvoice_error_notices",
        indexes = {
                @Index(name = "idx_einvoice_error_notices_original", columnList = "original_invoice_id"),
                @Index(name = "idx_einvoice_error_notices_mod_req", columnList = "modification_request_id")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EInvoiceErrorNotice {

    @Id
    @Column(name = "notice_id", nullable = false, updatable = false)
    private UUID noticeId;

    @Column(name = "notice_code", nullable = false, unique = true, length = 60)
    private String noticeCode;

    @Column(name = "original_invoice_id", nullable = false, updatable = false)
    private UUID originalInvoiceId;

    @Column(name = "resulting_invoice_id")
    private UUID resultingInvoiceId;

    @Column(name = "modification_request_id")
    private UUID modificationRequestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 30)
    private EInvoiceActionType actionType;

    @Enumerated(EnumType.STRING)
    @Column(name = "error_category", nullable = false, length = 40)
    private EInvoiceErrorCategory errorCategory;

    @Column(name = "agreement_doc_no", length = 100)
    private String agreementDocNo;

    @Column(name = "agreement_date")
    private LocalDate agreementDate;

    @Column(name = "agreement_file_url", columnDefinition = "TEXT")
    private String agreementFileUrl;

    @Column(name = "legal_reference_text", nullable = false, columnDefinition = "TEXT")
    private String legalReferenceText;

    @Column(name = "error_reason", nullable = false, columnDefinition = "TEXT")
    private String errorReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "tax_authority_status", nullable = false, length = 30)
    @Builder.Default
    private TaxAuthorityNoticeStatus taxAuthorityStatus = TaxAuthorityNoticeStatus.SUBMITTED;

    @Column(name = "provider_reference_id", length = 100)
    private String providerReferenceId;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        if (noticeId == null) noticeId = UUID.randomUUID();
        if (taxAuthorityStatus == null) taxAuthorityStatus = TaxAuthorityNoticeStatus.SUBMITTED;
        OffsetDateTime now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
