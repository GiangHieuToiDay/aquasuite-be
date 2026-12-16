package com.aquasuite.ims.integration.sales;

import com.aquasuite.ims.entity.sales.EInvoiceErrorNotice;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.sales.TaxAuthorityNoticeStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Port chuẩn giao tiếp với nhà cung cấp Hóa đơn điện tử (MISA meInvoice, Viettel S-Invoice, VNPT Invoice, hoặc Manual/Sandbox)
 * phục vụ phát hành, lập Thông báo sai sót 04/SS-HĐĐT và lập Hóa đơn Điều chỉnh/Thay thế theo NĐ 70/2025/NĐ-CP.
 */
public interface ElectronicInvoiceProviderAdapter {

    String providerCode();

    IssueResult issueInvoice(SalesInvoice invoice, List<SalesInvoiceItem> items, String invoiceSymbol);

    Notice04SsResult submitNotice04Ss(SalesInvoice invoice, EInvoiceErrorNotice notice);

    AdjustReplaceResult issueAdjustmentOrReplacement(
            SalesInvoice originalInvoice,
            SalesInvoice newInvoice,
            List<SalesInvoiceItem> newItems,
            EInvoiceErrorNotice notice);

    record IssueResult(
            String providerCode,
            String providerInvoiceId,
            String invoiceSymbol,
            OffsetDateTime signedAt,
            String lookupCode,
            Map<String, Object> sanitizedRequestSummary,
            Map<String, Object> sanitizedResponseSummary
    ) {
    }

    record Notice04SsResult(
            String providerCode,
            TaxAuthorityNoticeStatus taxAuthorityStatus,
            String providerReferenceId,
            OffsetDateTime processedAt,
            Map<String, Object> sanitizedRequestSummary,
            Map<String, Object> sanitizedResponseSummary
    ) {
    }

    record AdjustReplaceResult(
            String providerCode,
            String providerInvoiceId,
            String invoiceSymbol,
            OffsetDateTime signedAt,
            String lookupCode,
            TaxAuthorityNoticeStatus taxAuthorityStatus,
            String providerReferenceId,
            Map<String, Object> sanitizedRequestSummary,
            Map<String, Object> sanitizedResponseSummary
    ) {
    }
}
