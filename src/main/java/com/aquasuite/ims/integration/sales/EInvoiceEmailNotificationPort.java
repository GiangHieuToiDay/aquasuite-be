package com.aquasuite.ims.integration.sales;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Port gửi email bản thể hiện và thông tin tra cứu Hóa đơn điện tử cho khách hàng.
 */
public interface EInvoiceEmailNotificationPort {

    void sendEInvoiceNotification(EInvoiceEmailPayload payload);

    record EInvoiceEmailPayload(
            String recipientEmail,
            String customerName,
            String invoiceCode,
            String providerInvoiceId,
            String invoiceSymbol,
            OffsetDateTime signedAt,
            BigDecimal totalAmount,
            String lookupCode,
            String providerCode,
            String legalReferenceText,
            String customMessage
    ) {
    }
}
