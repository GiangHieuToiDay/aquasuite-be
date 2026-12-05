package com.aquasuite.ims.dto.finance.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RefundCandidateResponse {
    UUID refundTransactionId;
    String transactionCode;
    UUID orderId;
    String orderCode;
    UUID customerId;
    String customerCode;
    String customerName;
    String customerPhone;
    UUID invoiceId;
    BigDecimal amount;
    String paymentMethod;
    String status;
    String description;
    OffsetDateTime transactionDate;
    UUID createdBy;
    String createdByName;
    boolean hasActiveVoucher;
}
