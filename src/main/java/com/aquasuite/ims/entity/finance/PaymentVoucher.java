package com.aquasuite.ims.entity.finance;

import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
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
import java.util.UUID;

@Entity
@Table(
        name = "payment_vouchers",
        indexes = {
                @Index(name = "idx_payment_vouchers_status_date", columnList = "status, voucher_date"),
                @Index(name = "idx_payment_vouchers_category_pnl", columnList = "voucher_category, is_pnl_counted, status"),
                @Index(name = "idx_payment_vouchers_cash_account", columnList = "cash_account_id, status"),
                @Index(name = "idx_payment_vouchers_supplier", columnList = "supplier_id"),
                @Index(name = "idx_payment_vouchers_refund_tx", columnList = "linked_refund_transaction_id")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentVoucher {

    @Id
    @Column(name = "voucher_id", nullable = false, updatable = false)
    private UUID voucherId;

    @Column(name = "idempotency_key", unique = true)
    private UUID idempotencyKey;

    @Column(name = "voucher_code", nullable = false, unique = true, length = 60)
    private String voucherCode;

    @Column(name = "voucher_book", nullable = false, length = 30)
    @Builder.Default
    private String voucherBook = "SQ-2026";

    @Enumerated(EnumType.STRING)
    @Column(name = "voucher_category", nullable = false, length = 40)
    private PaymentVoucherCategory voucherCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "payee_type", nullable = false, length = 20)
    private PayeeType payeeType;

    @Column(name = "supplier_id")
    private UUID supplierId;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "linked_refund_transaction_id")
    private UUID linkedRefundTransactionId;

    @Column(name = "source_goods_receipt_id", updatable = false)
    private UUID sourceGoodsReceiptId;

    @Column(name = "cash_account_id", nullable = false)
    private UUID cashAccountId;

    @Column(name = "target_cash_account_id")
    private UUID targetCashAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 30)
    private VoucherPaymentMethod paymentMethod;

    @Column(name = "debit_account", nullable = false, length = 20)
    private String debitAccount;

    @Column(name = "credit_account", nullable = false, length = 20)
    private String creditAccount;

    @Column(name = "is_pnl_counted", nullable = false)
    @Builder.Default
    private Boolean isPnlCounted = false;

    @Column(name = "voucher_date", nullable = false)
    private LocalDate voucherDate;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "payment_discount_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal paymentDiscountAmount = BigDecimal.ZERO;

    @Column(name = "recipient_name", nullable = false, length = 200)
    private String recipientName;

    @Column(name = "recipient_address", columnDefinition = "TEXT")
    private String recipientAddress;

    @Column(name = "recipient_bank_name", length = 150)
    private String recipientBankName;

    @Column(name = "recipient_bank_account", length = 60)
    private String recipientBankAccount;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "attached_doc_count", nullable = false)
    @Builder.Default
    private Integer attachedDocCount = 0;

    @Column(name = "attached_doc_refs", columnDefinition = "TEXT")
    private String attachedDocRefs;

    @Column(name = "bank_reference_no", length = 100)
    private String bankReferenceNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private PaymentVoucherStatus status = PaymentVoucherStatus.DRAFT;

    @Column(name = "requires_owner_approval", nullable = false)
    @Builder.Default
    private Boolean requiresOwnerApproval = false;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "void_reason", columnDefinition = "TEXT")
    private String voidReason;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    @Column(name = "rejected_by")
    private UUID rejectedBy;

    @Column(name = "rejected_at")
    private OffsetDateTime rejectedAt;

    @Column(name = "paid_by")
    private UUID paidBy;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    @Column(name = "voided_by")
    private UUID voidedBy;

    @Column(name = "voided_at")
    private OffsetDateTime voidedAt;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Integer version = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        if (voucherId == null) voucherId = UUID.randomUUID();
        if (voucherBook == null) voucherBook = "SQ-2026";
        if (isPnlCounted == null) isPnlCounted = false;
        if (voucherDate == null) voucherDate = LocalDate.now();
        if (paymentDiscountAmount == null) paymentDiscountAmount = BigDecimal.ZERO;
        if (attachedDocCount == null) attachedDocCount = 0;
        if (status == null) status = PaymentVoucherStatus.DRAFT;
        if (requiresOwnerApproval == null) requiresOwnerApproval = false;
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
