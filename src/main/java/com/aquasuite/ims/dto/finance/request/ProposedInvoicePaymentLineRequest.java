package com.aquasuite.ims.dto.finance.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProposedInvoicePaymentLineRequest(
        @NotNull(message = "Hóa đơn nhà cung cấp là bắt buộc")
        UUID supplierInvoiceId,

        @NotNull(message = "Số tiền phân bổ thanh toán là bắt buộc")
        @DecimalMin(value = "0.00", message = "Số tiền phân bổ không được âm")
        @Digits(integer = 13, fraction = 2, message = "Số tiền phân bổ không hợp lệ")
        BigDecimal allocatedAmount,

        @DecimalMin(value = "0.00", message = "Chiết khấu thanh toán không được âm")
        @Digits(integer = 13, fraction = 2, message = "Chiết khấu thanh toán không hợp lệ")
        BigDecimal discountAmount
) {}
