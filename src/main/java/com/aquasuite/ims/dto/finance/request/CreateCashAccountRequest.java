package com.aquasuite.ims.dto.finance.request;

import com.aquasuite.ims.enums.finance.CashAccountType;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateCashAccountRequest {

    @NotBlank(message = "Mã tài khoản quỹ không được để trống")
    @Size(max = 50, message = "Mã tài khoản quỹ tối đa 50 ký tự")
    String accountCode;

    @NotBlank(message = "Tên tài khoản quỹ không được để trống")
    @Size(max = 150, message = "Tên tài khoản quỹ tối đa 150 ký tự")
    String accountName;

    @NotNull(message = "Loại tài khoản quỹ (CASH/BANK) là bắt buộc")
    CashAccountType accountType;

    @Size(max = 150, message = "Tên ngân hàng tối đa 150 ký tự")
    String bankName;

    @Size(max = 150, message = "Chi nhánh ngân hàng tối đa 150 ký tự")
    String bankBranch;

    @Size(max = 60, message = "Số tài khoản ngân hàng tối đa 60 ký tự")
    String bankAccountNo;

    @Size(max = 150, message = "Tên chủ tài khoản tối đa 150 ký tự")
    String accountHolder;

    @DecimalMin(value = "0.00", message = "Số dư ban đầu không được âm")
    @Digits(integer = 13, fraction = 2, message = "Số dư ban đầu tối đa 13 chữ số nguyên và 2 chữ số thập phân")
    BigDecimal openingBalance;

    @DecimalMin(value = "0.00", message = "Ngưỡng cảnh báo tồn quỹ tối thiểu không được âm")
    @Digits(integer = 13, fraction = 2, message = "Ngưỡng cảnh báo tối đa 13 chữ số nguyên và 2 chữ số thập phân")
    BigDecimal minAlertBalance;

    Boolean isDefault;

    String note;
}
