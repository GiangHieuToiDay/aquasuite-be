package com.aquasuite.ims.dto.finance.request;

import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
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
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreatePaymentVoucherRequest {

    @NotNull(message = "Mã chống gửi trùng (idempotencyKey) là bắt buộc")
    UUID idempotencyKey;

    @Size(max = 30, message = "Quyển số tối đa 30 ký tự")
    String voucherBook;

    @NotNull(message = "Loại chứng từ chi là bắt buộc")
    PaymentVoucherCategory voucherCategory;

    @NotNull(message = "Đối tượng nhận tiền là bắt buộc")
    PayeeType payeeType;

    UUID supplierId;

    UUID customerId;

    UUID orderId;

    UUID linkedRefundTransactionId;

    @NotNull(message = "Tài khoản quỹ chi tiền là bắt buộc")
    UUID cashAccountId;

    UUID targetCashAccountId;

    @NotNull(message = "Phương thức chi tiền là bắt buộc")
    VoucherPaymentMethod paymentMethod;

    Boolean isPnlCounted;

    LocalDate voucherDate;

    @NotNull(message = "Số tiền chi là bắt buộc")
    @DecimalMin(value = "0.01", message = "Số tiền chi phải lớn hơn 0")
    @Digits(integer = 13, fraction = 2, message = "Số tiền chi tối đa 13 chữ số nguyên và 2 chữ số thập phân")
    BigDecimal amount;

    @DecimalMin(value = "0.00", message = "Chiết khấu thanh toán không được âm")
    @Digits(integer = 13, fraction = 2, message = "Chiết khấu thanh toán tối đa 13 chữ số nguyên và 2 chữ số thập phân")
    BigDecimal paymentDiscountAmount;

    @NotBlank(message = "Tên người nhận tiền không được để trống")
    @Size(max = 200, message = "Tên người nhận tiền tối đa 200 ký tự")
    String recipientName;

    String recipientAddress;

    @Size(max = 150, message = "Tên ngân hàng người nhận tối đa 150 ký tự")
    String recipientBankName;

    @Size(max = 60, message = "Số tài khoản người nhận tối đa 60 ký tự")
    String recipientBankAccount;

    @NotBlank(message = "Lý do chi tiền không được để trống")
    String reason;

    @Min(value = 0, message = "Số lượng chứng từ gốc không được âm")
    Integer attachedDocCount;

    String attachedDocRefs;

    Boolean submitImmediately;

    List<@NotNull(message = "Dòng phân bổ hóa đơn không được null") @Valid VoucherSupplierAllocationItemRequest> supplierAllocations;
}
