package com.aquasuite.ims.dto.finance.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VoucherSupplierAllocationItemRequest {

    @NotNull(message = "Mã hóa đơn nhà cung cấp là bắt buộc")
    UUID supplierInvoiceId;

    @NotNull(message = "Số tiền phân bổ là bắt buộc")
    @DecimalMin(value = "0.01", message = "Số tiền phân bổ phải lớn hơn 0")
    @Digits(integer = 13, fraction = 2, message = "Số tiền phân bổ tối đa 13 chữ số nguyên và 2 chữ số thập phân")
    BigDecimal allocatedAmount;

    @DecimalMin(value = "0.00", message = "Chiết khấu thanh toán không được âm")
    @Digits(integer = 13, fraction = 2, message = "Chiết khấu thanh toán tối đa 13 chữ số nguyên và 2 chữ số thập phân")
    BigDecimal discountAmount;
}
