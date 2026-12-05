package com.aquasuite.ims.dto.finance.request;

import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProposeSupplierPaymentVoucherRequest(
        @NotNull(message = "Nhà cung cấp là bắt buộc")
        UUID supplierId,

        @NotNull(message = "Tài khoản quỹ chi tiền là bắt buộc")
        UUID cashAccountId,

        @NotNull(message = "Phương thức thanh toán là bắt buộc")
        VoucherPaymentMethod paymentMethod,

        String allocationMode,

        @DecimalMin(value = "0.01", message = "Tổng số tiền đề nghị thanh toán phải lớn hơn 0")
        @Digits(integer = 13, fraction = 2, message = "Tổng số tiền đề nghị thanh toán không hợp lệ")
        BigDecimal totalPayAmount,

        @DecimalMin(value = "0.00", message = "Tổng chiết khấu thanh toán không được âm")
        @Digits(integer = 13, fraction = 2, message = "Tổng chiết khấu thanh toán không hợp lệ")
        BigDecimal totalDiscountAmount,

        @Valid
        List<@NotNull(message = "Dòng phân bổ thanh toán không được rỗng") @Valid ProposedInvoicePaymentLineRequest> specificLines,

        @Size(max = 2000, message = "Nội dung chi không được vượt quá 2000 ký tự")
        String reason,

        Boolean submitImmediately
) {}
