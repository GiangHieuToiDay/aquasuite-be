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
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PaymentVoucherListItemResponse {
    UUID voucherId;
    String voucherCode;
    String voucherBook;
    PaymentVoucherCategory voucherCategory;
    PayeeType payeeType;
    UUID supplierId;
    String supplierName;
    UUID customerId;
    String customerName;
    UUID orderId;
    String orderCode;
    UUID linkedRefundTransactionId;
    UUID cashAccountId;
    String cashAccountCode;
    String cashAccountName;
    UUID targetCashAccountId;
    String targetCashAccountName;
    VoucherPaymentMethod paymentMethod;
    String debitAccount;
    String creditAccount;
    Boolean isPnlCounted;
    LocalDate voucherDate;
    BigDecimal amount;
    BigDecimal paymentDiscountAmount;
    String recipientName;
    String reason;
    PaymentVoucherStatus status;
    Boolean requiresOwnerApproval;
    String officialFormType;
    UUID createdBy;
    String createdByName;
    UUID approvedBy;
    String approvedByName;
    OffsetDateTime approvedAt;
    UUID paidBy;
    String paidByName;
    OffsetDateTime paidAt;
    OffsetDateTime createdAt;
}
