package com.aquasuite.ims.dto.sales.request;

import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Payload phát hành Hóa đơn điện tử qua ElectronicInvoiceProviderAdapter (hỗ trợ idempotency).
 */
public record IssueElectronicInvoiceRequest(
        UUID idempotencyKey,
        @Size(max = 50, message = "Mã nhà cung cấp HĐĐT tối đa 50 ký tự")
        String providerCode,
        @Size(max = 20, message = "Ký hiệu hóa đơn tối đa 20 ký tự")
        String invoiceSymbol,
        Boolean useExternalApi
) {
}
