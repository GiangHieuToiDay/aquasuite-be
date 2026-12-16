package com.aquasuite.ims.integration.sales;

import com.aquasuite.ims.entity.sales.EInvoiceErrorNotice;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.sales.TaxAuthorityNoticeStatus;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Adapter mặc định an toàn (Manual / Sandbox) khi chưa cấu hình kết nối API thực tế tới nhà cung cấp HĐĐT.
 * Hỗ trợ mô phỏng chuẩn MISA_MEINVOICE, VIETTEL_SINVOICE, VNPT_INVOICE và MANUAL_SANDBOX với số hóa đơn
 * 8 chữ số (0000XXXX), ký hiệu mặc định 1C26TAA và mã chấp thuận CQT.
 */
@Primary
@Component
public class ManualElectronicInvoiceAdapter implements ElectronicInvoiceProviderAdapter {

    public static final String PROVIDER_CODE = "MANUAL_SANDBOX";
    public static final String DEFAULT_INVOICE_SYMBOL = "1C26TAA";
    public static final Set<String> SUPPORTED_SANDBOX_PROVIDERS = Set.of(
            "MANUAL",
            PROVIDER_CODE,
            "MISA_MEINVOICE",
            "VIETTEL_SINVOICE",
            "VNPT_INVOICE"
    );

    @Override
    public String providerCode() {
        return PROVIDER_CODE;
    }

    public boolean supports(String requestedProviderCode) {
        if (requestedProviderCode == null || requestedProviderCode.isBlank()) {
            return true;
        }
        return SUPPORTED_SANDBOX_PROVIDERS.contains(requestedProviderCode.trim().toUpperCase());
    }

    @Override
    public IssueResult issueInvoice(SalesInvoice invoice, List<SalesInvoiceItem> items, String invoiceSymbol) {
        UUID invoiceId = invoice.getInvoiceId() != null ? invoice.getInvoiceId() : UUID.randomUUID();
        String effectiveProvider = resolveEffectiveProvider(invoice.getProviderCode());
        String symbol = resolveSymbol(invoiceSymbol, invoice.getInvoiceSymbol());
        String eInvoiceNo = generateDeterministicEInvoiceNo(invoiceId);
        OffsetDateTime signedAt = OffsetDateTime.now();
        String lookupCode = generateLookupCode(invoiceId);

        Map<String, Object> reqSummary = new LinkedHashMap<>();
        reqSummary.put("mode", PROVIDER_CODE);
        reqSummary.put("requestedProvider", effectiveProvider);
        reqSummary.put("invoiceCode", invoice.getInvoiceCode());
        reqSummary.put("invoiceSymbol", symbol);
        reqSummary.put("itemCount", items != null ? items.size() : 0);
        reqSummary.put("totalAmount", invoice.getTotalAmount());

        Map<String, Object> resSummary = new LinkedHashMap<>();
        resSummary.put("mode", PROVIDER_CODE);
        resSummary.put("providerCode", effectiveProvider);
        resSummary.put("providerInvoiceId", eInvoiceNo);
        resSummary.put("invoiceSymbol", symbol);
        resSummary.put("signedAt", signedAt.toString());
        resSummary.put("lookupCode", lookupCode);

        return new IssueResult(effectiveProvider, eInvoiceNo, symbol, signedAt, lookupCode, reqSummary, resSummary);
    }

    @Override
    public Notice04SsResult submitNotice04Ss(SalesInvoice invoice, EInvoiceErrorNotice notice) {
        UUID noticeId = notice.getNoticeId() != null ? notice.getNoticeId() : UUID.randomUUID();
        String effectiveProvider = resolveEffectiveProvider(invoice.getProviderCode());
        OffsetDateTime now = OffsetDateTime.now();
        String taxRef = "CQT-04SS-" + shortHex(noticeId, 8);

        Map<String, Object> reqSummary = new LinkedHashMap<>();
        reqSummary.put("mode", PROVIDER_CODE);
        reqSummary.put("noticeCode", notice.getNoticeCode());
        reqSummary.put("originalInvoiceId", invoice.getInvoiceId());
        reqSummary.put("originalProviderInvoiceId", invoice.getProviderInvoiceId());
        reqSummary.put("errorCategory", notice.getErrorCategory() != null ? notice.getErrorCategory().name() : null);

        Map<String, Object> resSummary = new LinkedHashMap<>();
        resSummary.put("mode", PROVIDER_CODE);
        resSummary.put("providerCode", effectiveProvider);
        resSummary.put("taxAuthorityStatus", TaxAuthorityNoticeStatus.ACCEPTED.name());
        resSummary.put("providerReferenceId", taxRef);
        resSummary.put("processedAt", now.toString());

        return new Notice04SsResult(
                effectiveProvider,
                TaxAuthorityNoticeStatus.ACCEPTED,
                taxRef,
                now,
                reqSummary,
                resSummary);
    }

    @Override
    public AdjustReplaceResult issueAdjustmentOrReplacement(
            SalesInvoice originalInvoice,
            SalesInvoice newInvoice,
            List<SalesInvoiceItem> newItems,
            EInvoiceErrorNotice notice) {
        UUID newInvoiceId = newInvoice.getInvoiceId() != null ? newInvoice.getInvoiceId() : UUID.randomUUID();
        String effectiveProvider = resolveEffectiveProvider(
                newInvoice.getProviderCode() != null ? newInvoice.getProviderCode() : originalInvoice.getProviderCode());
        String symbol = resolveSymbol(newInvoice.getInvoiceSymbol(), originalInvoice.getInvoiceSymbol());
        String newEInvoiceNo = generateDeterministicEInvoiceNo(newInvoiceId);
        OffsetDateTime signedAt = OffsetDateTime.now();
        String lookupCode = generateLookupCode(newInvoiceId);
        String actionName = notice.getActionType() != null ? notice.getActionType().name() : "ADJUSTMENT";
        String taxRef = "CQT-" + actionName + "-" + shortHex(newInvoiceId, 8);

        Map<String, Object> reqSummary = new LinkedHashMap<>();
        reqSummary.put("mode", PROVIDER_CODE);
        reqSummary.put("actionType", actionName);
        reqSummary.put("originalInvoiceCode", originalInvoice.getInvoiceCode());
        reqSummary.put("originalProviderInvoiceId", originalInvoice.getProviderInvoiceId());
        reqSummary.put("newInvoiceCode", newInvoice.getInvoiceCode());
        reqSummary.put("invoiceSymbol", symbol);
        reqSummary.put("agreementDocNo", notice.getAgreementDocNo());
        reqSummary.put("itemCount", newItems != null ? newItems.size() : 0);
        reqSummary.put("totalAmount", newInvoice.getTotalAmount());

        Map<String, Object> resSummary = new LinkedHashMap<>();
        resSummary.put("mode", PROVIDER_CODE);
        resSummary.put("providerCode", effectiveProvider);
        resSummary.put("providerInvoiceId", newEInvoiceNo);
        resSummary.put("invoiceSymbol", symbol);
        resSummary.put("signedAt", signedAt.toString());
        resSummary.put("lookupCode", lookupCode);
        resSummary.put("taxAuthorityStatus", TaxAuthorityNoticeStatus.ACCEPTED.name());
        resSummary.put("providerReferenceId", taxRef);

        return new AdjustReplaceResult(
                effectiveProvider,
                newEInvoiceNo,
                symbol,
                signedAt,
                lookupCode,
                TaxAuthorityNoticeStatus.ACCEPTED,
                taxRef,
                reqSummary,
                resSummary);
    }

    public static String generateDeterministicEInvoiceNo(UUID invoiceId) {
        long mixed = Math.abs(invoiceId.getMostSignificantBits() ^ invoiceId.getLeastSignificantBits());
        long number = (mixed % 9999L) + 1L;
        return String.format("0000%04d", number);
    }

    public static String generateLookupCode(UUID invoiceId) {
        return "MTC-" + shortHex(invoiceId, 12);
    }

    private static String resolveEffectiveProvider(String requestedProvider) {
        if (requestedProvider == null || requestedProvider.isBlank()
                || "MANUAL".equalsIgnoreCase(requestedProvider.trim())) {
            return PROVIDER_CODE;
        }
        return requestedProvider.trim().toUpperCase();
    }

    private static String resolveSymbol(String preferred, String fallback) {
        if (preferred != null && !preferred.isBlank()) {
            return preferred.trim().toUpperCase();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim().toUpperCase();
        }
        return DEFAULT_INVOICE_SYMBOL;
    }

    private static String shortHex(UUID id, int length) {
        String raw = id.toString().replace("-", "").toUpperCase();
        return raw.substring(0, Math.min(length, raw.length()));
    }
}
