package com.aquasuite.ims.dto.finance.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CreateSupplierInvoiceRequest(
        @NotNull(message = "Nhà cung cấp là bắt buộc")
        UUID supplierId,

        UUID purchaseOrderId,

        List<UUID> goodsReceiptIds,

        @NotBlank(message = "Số hóa đơn nhà cung cấp là bắt buộc")
        @Size(max = 100, message = "Số hóa đơn nhà cung cấp không được vượt quá 100 ký tự")
        String supplierInvoiceNo,

        @Size(max = 30, message = "Ký hiệu hóa đơn không được vượt quá 30 ký tự")
        String invoiceSymbol,

        @NotNull(message = "Ngày lập hóa đơn là bắt buộc")
        LocalDate invoiceDate,

        LocalDate dueDate,

        @DecimalMin(value = "0.00", message = "Chiết khấu hóa đơn không được âm")
        @Digits(integer = 13, fraction = 2, message = "Chiết khấu hóa đơn không hợp lệ")
        BigDecimal discountAmount,

        @DecimalMin(value = "0.00", message = "Chi phí mua hàng phân bổ không được âm")
        @Digits(integer = 13, fraction = 2, message = "Chi phí mua hàng phân bổ không hợp lệ")
        BigDecimal landedCostAmount,

        @Size(max = 2000, message = "Đường dẫn chứng từ không được vượt quá 2000 ký tự")
        String attachmentUrl,

        @Size(max = 2000, message = "Ghi chú không được vượt quá 2000 ký tự")
        String note,

        @NotEmpty(message = "Hóa đơn nhà cung cấp phải có ít nhất một dòng hàng hóa")
        @Valid
        List<@NotNull(message = "Dòng hàng hóa không được rỗng") @Valid SupplierInvoiceItemRequest> items
) {}
