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
public record SupplierInvoiceItemRequest(
        UUID purchaseOrderItemId,

        @NotNull(message = "Biến thể sản phẩm là bắt buộc")
        UUID variantId,

        @NotNull(message = "Số lượng trên hóa đơn là bắt buộc")
        @DecimalMin(value = "0.01", message = "Số lượng trên hóa đơn phải lớn hơn 0")
        @Digits(integer = 10, fraction = 2, message = "Số lượng hóa đơn không hợp lệ")
        BigDecimal invoicedQty,

        @NotNull(message = "Đơn giá trên hóa đơn là bắt buộc")
        @DecimalMin(value = "0.00", message = "Đơn giá hóa đơn không được âm")
        @Digits(integer = 13, fraction = 2, message = "Đơn giá hóa đơn không hợp lệ")
        BigDecimal invoicedUnitCost,

        @DecimalMin(value = "0.00", message = "Chiết khấu dòng hàng không được âm")
        @Digits(integer = 13, fraction = 2, message = "Chiết khấu dòng hàng không hợp lệ")
        BigDecimal discountAmount,

        @DecimalMin(value = "0.00", message = "Thuế suất VAT không được âm")
        @Digits(integer = 3, fraction = 2, message = "Thuế suất VAT không hợp lệ")
        BigDecimal vatRate
) {}
