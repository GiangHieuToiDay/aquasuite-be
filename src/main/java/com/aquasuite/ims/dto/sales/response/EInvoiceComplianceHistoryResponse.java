package com.aquasuite.ims.dto.sales.response;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * DTO tổng hợp lịch sử tuân thủ HĐĐT, chuỗi hóa đơn gốc <-> điều chỉnh/thay thế,
 * danh sách thông báo 04/SS-HĐĐT và nhật ký tích hợp.
 */
public record EInvoiceComplianceHistoryResponse(
        UUID invoiceId,
        String invoiceCode,
        UUID orderId,
        String orderCode,
        String invoiceType,
        String status,
        String invoiceSymbol,
        String providerCode,
        String providerInvoiceId,
        OffsetDateTime signedAt,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal taxAmount,
        BigDecimal totalAmount,
        String note,
        boolean canCancelDraft,
        boolean signedEInvoiceLockedFromCancel,
        UUID originalInvoiceId,
        String originalInvoiceCode,
        List<String> resultingInvoiceCodes,
        List<LinkedResultingInvoiceSummary> resultingInvoices,
        List<EInvoiceErrorNoticeResponse> notices,
        List<EInvoiceIntegrationLogResponse> logs
) {
    public record LinkedResultingInvoiceSummary(
            UUID invoiceId,
            String invoiceCode,
            String invoiceType,
            String status,
            String invoiceSymbol,
            String providerInvoiceId,
            OffsetDateTime signedAt,
            BigDecimal totalAmount
    ) {
    }
}
