package com.aquasuite.ims.dto.sales.response;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * DTO nhật ký tích hợp nhà cung cấp Hóa đơn điện tử và gửi email thông báo HĐĐT.
 */
public record EInvoiceIntegrationLogResponse(
        UUID logId,
        UUID invoiceId,
        UUID idempotencyKey,
        String providerCode,
        String actionName,
        Map<String, Object> requestSummary,
        Map<String, Object> responseSummary,
        String status,
        String errorMessage,
        UUID actorId,
        OffsetDateTime createdAt
) {
}
