package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProposedPaymentVoucherResponse(
        UUID voucherId,
        String voucherCode,
        PaymentVoucherStatus status,
        BigDecimal amount,
        BigDecimal discountAmount,
        boolean requiresOwnerApproval,
        int allocatedInvoiceCount
) {}
