package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SupplierPaymentHistoryItemResponse(
        UUID allocationId,
        UUID voucherId,
        String voucherCode,
        PaymentVoucherStatus voucherStatus,
        LocalDate voucherDate,
        VoucherPaymentMethod paymentMethod,
        BigDecimal allocatedAmount,
        BigDecimal discountAmount,
        SupplierAllocationStatus allocationStatus,
        OffsetDateTime paidAt
) {}
