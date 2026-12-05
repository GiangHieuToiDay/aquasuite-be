package com.aquasuite.ims.dto.finance.request;

import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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
public class UpdateCashAccountRequest {

    @Size(max = 150, message = "Tên tài khoản quỹ tối đa 150 ký tự")
    String accountName;

    @Size(max = 150, message = "Tên ngân hàng tối đa 150 ký tự")
    String bankName;

    @Size(max = 150, message = "Chi nhánh ngân hàng tối đa 150 ký tự")
    String bankBranch;

    @Size(max = 60, message = "Số tài khoản ngân hàng tối đa 60 ký tự")
    String bankAccountNo;

    @Size(max = 150, message = "Tên chủ tài khoản tối đa 150 ký tự")
    String accountHolder;

    @DecimalMin(value = "0.00", message = "Ngưỡng cảnh báo tồn quỹ tối thiểu không được âm")
    @Digits(integer = 13, fraction = 2, message = "Ngưỡng cảnh báo tối đa 13 chữ số nguyên và 2 chữ số thập phân")
    BigDecimal minAlertBalance;

    Boolean isDefault;

    CashAccountStatus status;

    String note;
}
