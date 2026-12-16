package com.aquasuite.ims.dto.sales.request;

import com.aquasuite.ims.enums.sales.EInvoiceErrorCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Payload lập Thông báo hóa đơn điện tử có sai sót (Mẫu 04/SS-HĐĐT theo Nghị định 70/2025/NĐ-CP).
 * Chỉ áp dụng không lập lại hóa đơn khi sai tên hoặc địa chỉ người mua nhưng đúng MST và nội dung khác.
 */
public record CreateNotice04SsRequest(
        UUID idempotencyKey,
        @NotNull(message = "Loại sai sót hóa đơn không được để trống")
        EInvoiceErrorCategory errorCategory,
        @Size(max = 255, message = "Tên người mua đính chính tối đa 255 ký tự")
        String correctedBuyerName,
        @Size(max = 500, message = "Địa chỉ người mua đính chính tối đa 500 ký tự")
        String correctedBuyerAddress,
        @NotBlank(message = "Lý do sai sót không được để trống")
        @Size(max = 1000, message = "Lý do sai sót tối đa 1000 ký tự")
        String errorReason,
        UUID modificationRequestId
) {
}
