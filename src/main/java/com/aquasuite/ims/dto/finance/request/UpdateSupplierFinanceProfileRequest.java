package com.aquasuite.ims.dto.finance.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Builder;

import java.math.BigDecimal;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UpdateSupplierFinanceProfileRequest(
        @Size(max = 150, message = "Tên ngân hàng không được vượt quá 150 ký tự")
        String bankName,

        @Size(max = 150, message = "Chi nhánh ngân hàng không được vượt quá 150 ký tự")
        String bankBranch,

        @Size(max = 60, message = "Số tài khoản ngân hàng không được vượt quá 60 ký tự")
        String bankAccountNo,

        @Size(max = 150, message = "Tên chủ tài khoản không được vượt quá 150 ký tự")
        String bankAccountHolder,

        @Min(value = 0, message = "Kỳ hạn thanh toán mặc định phải lớn hơn hoặc bằng 0 ngày")
        Integer defaultPaymentTermDays,

        @DecimalMin(value = "0.00", message = "Hạn mức công nợ không được âm")
        @Digits(integer = 13, fraction = 2, message = "Hạn mức công nợ không hợp lệ")
        BigDecimal creditLimit,

        @Size(max = 2000, message = "Ghi chú không được vượt quá 2000 ký tự")
        String note
) {}
