package com.aquasuite.ims.dto.sales.request;

import com.aquasuite.ims.enums.sales.EInvoiceActionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Payload lập Biên bản thỏa thuận sai sót và phát hành Hóa đơn Điều chỉnh (+/-) hoặc Hóa đơn Thay thế
 * theo Nghị định 70/2025/NĐ-CP và Thông tư 32/2025/TT-BTC.
 */
public record AdjustOrReplaceEInvoiceRequest(
        UUID idempotencyKey,
        @NotNull(message = "Loại xử lý sai sót không được để trống")
        EInvoiceActionType actionType,
        @Size(max = 100, message = "Số biên bản thỏa thuận tối đa 100 ký tự")
        String agreementDocNo,
        LocalDate agreementDate,
        @Size(max = 2000, message = "Đường dẫn biên bản tối đa 2000 ký tự")
        String agreementFileUrl,
        @NotBlank(message = "Lý do điều chỉnh/thay thế không được để trống")
        @Size(max = 1000, message = "Lý do điều chỉnh/thay thế tối đa 1000 ký tự")
        String errorReason,
        UUID modificationRequestId,
        @Size(max = 20, message = "Ký hiệu hóa đơn tối đa 20 ký tự")
        String invoiceSymbol,
        BigDecimal adjustedSubtotal,
        BigDecimal adjustedDiscountAmount,
        BigDecimal adjustedTaxAmount,
        BigDecimal adjustedTotalAmount
) {
}
