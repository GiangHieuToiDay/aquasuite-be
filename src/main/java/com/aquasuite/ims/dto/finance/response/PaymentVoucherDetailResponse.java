package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PaymentVoucherDetailResponse {
    UUID voucherId;
    UUID idempotencyKey;
    String voucherCode;
    String voucherBook;
    PaymentVoucherCategory voucherCategory;
    PayeeType payeeType;
    UUID supplierId;
    String supplierCode;
    String supplierName;
    UUID customerId;
    String customerCode;
    String customerName;
    UUID orderId;
    String orderCode;
    UUID linkedRefundTransactionId;
    UUID cashAccountId;
    String cashAccountCode;
    String cashAccountName;
    String cashAccountBankName;
    String cashAccountBankNo;
    String cashAccountHolder;
    UUID targetCashAccountId;
    String targetCashAccountCode;
    String targetCashAccountName;
    VoucherPaymentMethod paymentMethod;
    String debitAccount;
    String creditAccount;
    Boolean isPnlCounted;
    LocalDate voucherDate;
    BigDecimal amount;
    BigDecimal paymentDiscountAmount;
    String amountInWords;
    String recipientName;
    String recipientAddress;
    String recipientBankName;
    String recipientBankAccount;
    String reason;
    Integer attachedDocCount;
    String attachedDocRefs;
    String bankReferenceNo;
    PaymentVoucherStatus status;
    Boolean requiresOwnerApproval;
    String rejectionReason;
    String voidReason;
    UUID createdBy;
    String createdByName;
    OffsetDateTime submittedAt;
    UUID approvedBy;
    String approvedByName;
    OffsetDateTime approvedAt;
    UUID rejectedBy;
    String rejectedByName;
    OffsetDateTime rejectedAt;
    UUID paidBy;
    String paidByName;
    OffsetDateTime paidAt;
    UUID voidedBy;
    String voidedByName;
    OffsetDateTime voidedAt;
    OffsetDateTime createdAt;
    OffsetDateTime updatedAt;
    OfficialFormMetadata officialForm;
    List<VoucherAllocationLineResponse> supplierAllocations;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class OfficialFormMetadata {
        String primaryFormCode;
        String primaryFormTitle;
        List<String> availableForms;
        String circularReference;
        String accountingEntry;
        String amountInWords;
        String receivedConfirmationText;
        String payerCompanyName;
        String payerBankName;
        String payerBankAccount;
        String payerAccountHolder;
    }
}
