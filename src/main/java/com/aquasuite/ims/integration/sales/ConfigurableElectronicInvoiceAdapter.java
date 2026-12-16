package com.aquasuite.ims.integration.sales;

import com.aquasuite.ims.entity.sales.EInvoiceErrorNotice;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.sales.TaxAuthorityNoticeStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.sales.EInvoiceErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adapter kết nối API bên ngoài cho Hóa đơn điện tử (MISA meInvoice / Viettel S-Invoice / VNPT Invoice).
 * Đọc cấu hình hoàn toàn từ biến môi trường (`aquasuite.einvoice.*`); không bao giờ lưu hay ghi log token.
 */
@Slf4j
@Component
public class ConfigurableElectronicInvoiceAdapter implements ElectronicInvoiceProviderAdapter {

    private static final String MISSING_ENV_HINT = "AQUASUITE_EINVOICE_BASE_URL / AQUASUITE_EINVOICE_API_TOKEN";

    private final RestClient restClient;
    private final String configuredProviderCode;
    private final boolean configured;

    @Autowired
    public ConfigurableElectronicInvoiceAdapter(
            RestClient.Builder builder,
            @Value("${aquasuite.einvoice.provider:MANUAL}") String providerCode,
            @Value("${aquasuite.einvoice.base-url:}") String baseUrl,
            @Value("${aquasuite.einvoice.api-token:}") String apiToken) {
        String trimmedUrl = baseUrl != null ? baseUrl.trim() : "";
        String trimmedToken = apiToken != null ? apiToken.trim() : "";
        this.configuredProviderCode = (providerCode != null && !providerCode.isBlank())
                ? providerCode.trim().toUpperCase()
                : "CONFIGURABLE_EXTERNAL";
        this.configured = !trimmedUrl.isEmpty() && !trimmedToken.isEmpty();
        if (this.configured) {
            var factory = new JdkClientHttpRequestFactory(
                    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
            factory.setReadTimeout(Duration.ofSeconds(15));
            this.restClient = builder.clone()
                    .baseUrl(trimmedUrl)
                    .requestFactory(factory)
                    .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + trimmedToken)
                    .build();
        } else {
            this.restClient = null;
        }
    }

    /** Constructor hỗ trợ unit test với RestClient giả lập (MockRestServiceServer). */
    ConfigurableElectronicInvoiceAdapter(RestClient restClient, String providerCode, boolean configured) {
        this.restClient = restClient;
        this.configuredProviderCode = (providerCode != null && !providerCode.isBlank())
                ? providerCode.trim().toUpperCase()
                : "CONFIGURABLE_EXTERNAL";
        this.configured = configured && restClient != null;
    }

    @Override
    public String providerCode() {
        return configuredProviderCode;
    }

    public boolean isConfigured() {
        return configured && restClient != null;
    }

    public void validateConfigured(boolean requireLiveProvider) {
        if (requireLiveProvider && !isConfigured()) {
            throw new AppException(EInvoiceErrorCode.PROVIDER_NOT_CONFIGURED, MISSING_ENV_HINT);
        }
    }

    @Override
    public IssueResult issueInvoice(SalesInvoice invoice, List<SalesInvoiceItem> items, String invoiceSymbol) {
        validateConfigured(true);
        String symbol = (invoiceSymbol != null && !invoiceSymbol.isBlank())
                ? invoiceSymbol.trim().toUpperCase()
                : ManualElectronicInvoiceAdapter.DEFAULT_INVOICE_SYMBOL;
        String effectiveProvider = resolveProvider(invoice.getProviderCode());

        Map<String, Object> sanitizedRequest = new LinkedHashMap<>();
        sanitizedRequest.put("providerCode", effectiveProvider);
        sanitizedRequest.put("invoiceId", invoice.getInvoiceId());
        sanitizedRequest.put("invoiceCode", invoice.getInvoiceCode());
        sanitizedRequest.put("invoiceSymbol", symbol);
        sanitizedRequest.put("subtotal", invoice.getSubtotal());
        sanitizedRequest.put("discountAmount", invoice.getDiscountAmount());
        sanitizedRequest.put("taxAmount", invoice.getTaxAmount());
        sanitizedRequest.put("totalAmount", invoice.getTotalAmount());
        sanitizedRequest.put("itemCount", items != null ? items.size() : 0);

        ExternalIssueResponse response = executePost("/api/einvoices/issue", sanitizedRequest, ExternalIssueResponse.class);
        if (response == null || response.providerInvoiceId() == null || response.providerInvoiceId().isBlank()) {
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED, "Nhà cung cấp không trả về mã HĐĐT hợp lệ");
        }

        OffsetDateTime signedAt = response.signedAt() != null ? response.signedAt() : OffsetDateTime.now();
        String resultSymbol = (response.invoiceSymbol() != null && !response.invoiceSymbol().isBlank())
                ? response.invoiceSymbol().trim().toUpperCase()
                : symbol;
        String lookupCode = (response.lookupCode() != null && !response.lookupCode().isBlank())
                ? response.lookupCode().trim()
                : ManualElectronicInvoiceAdapter.generateLookupCode(invoice.getInvoiceId());
        String returnedProvider = (response.providerCode() != null && !response.providerCode().isBlank())
                ? response.providerCode().trim().toUpperCase()
                : effectiveProvider;

        Map<String, Object> sanitizedResponse = new LinkedHashMap<>();
        sanitizedResponse.put("providerCode", returnedProvider);
        sanitizedResponse.put("providerInvoiceId", response.providerInvoiceId());
        sanitizedResponse.put("invoiceSymbol", resultSymbol);
        sanitizedResponse.put("signedAt", signedAt.toString());
        sanitizedResponse.put("lookupCode", lookupCode);

        return new IssueResult(
                returnedProvider,
                response.providerInvoiceId().trim(),
                resultSymbol,
                signedAt,
                lookupCode,
                sanitizedRequest,
                sanitizedResponse);
    }

    @Override
    public Notice04SsResult submitNotice04Ss(SalesInvoice invoice, EInvoiceErrorNotice notice) {
        validateConfigured(true);
        String effectiveProvider = resolveProvider(invoice.getProviderCode());

        Map<String, Object> sanitizedRequest = new LinkedHashMap<>();
        sanitizedRequest.put("providerCode", effectiveProvider);
        sanitizedRequest.put("noticeCode", notice.getNoticeCode());
        sanitizedRequest.put("originalInvoiceId", invoice.getInvoiceId());
        sanitizedRequest.put("originalProviderInvoiceId", invoice.getProviderInvoiceId());
        sanitizedRequest.put("invoiceSymbol", invoice.getInvoiceSymbol());
        sanitizedRequest.put("errorCategory", notice.getErrorCategory() != null ? notice.getErrorCategory().name() : null);
        sanitizedRequest.put("errorReason", notice.getErrorReason());

        ExternalNoticeResponse response = executePost("/api/einvoices/notice-04ss", sanitizedRequest, ExternalNoticeResponse.class);
        if (response == null) {
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED, "Không nhận được phản hồi Mẫu 04/SS-HĐĐT");
        }

        TaxAuthorityNoticeStatus taxStatus = parseTaxStatus(response.taxAuthorityStatus(), TaxAuthorityNoticeStatus.SUBMITTED);
        OffsetDateTime processedAt = response.processedAt() != null ? response.processedAt() : OffsetDateTime.now();

        Map<String, Object> sanitizedResponse = new LinkedHashMap<>();
        sanitizedResponse.put("providerCode", effectiveProvider);
        sanitizedResponse.put("taxAuthorityStatus", taxStatus.name());
        sanitizedResponse.put("providerReferenceId", response.providerReferenceId());
        sanitizedResponse.put("processedAt", processedAt.toString());

        return new Notice04SsResult(
                effectiveProvider,
                taxStatus,
                response.providerReferenceId(),
                processedAt,
                sanitizedRequest,
                sanitizedResponse);
    }

    @Override
    public AdjustReplaceResult issueAdjustmentOrReplacement(
            SalesInvoice originalInvoice,
            SalesInvoice newInvoice,
            List<SalesInvoiceItem> newItems,
            EInvoiceErrorNotice notice) {
        validateConfigured(true);
        String effectiveProvider = resolveProvider(
                newInvoice.getProviderCode() != null ? newInvoice.getProviderCode() : originalInvoice.getProviderCode());
        String symbol = (newInvoice.getInvoiceSymbol() != null && !newInvoice.getInvoiceSymbol().isBlank())
                ? newInvoice.getInvoiceSymbol().trim().toUpperCase()
                : (originalInvoice.getInvoiceSymbol() != null ? originalInvoice.getInvoiceSymbol()
                        : ManualElectronicInvoiceAdapter.DEFAULT_INVOICE_SYMBOL);

        Map<String, Object> sanitizedRequest = new LinkedHashMap<>();
        sanitizedRequest.put("providerCode", effectiveProvider);
        sanitizedRequest.put("actionType", notice.getActionType() != null ? notice.getActionType().name() : null);
        sanitizedRequest.put("originalInvoiceId", originalInvoice.getInvoiceId());
        sanitizedRequest.put("originalProviderInvoiceId", originalInvoice.getProviderInvoiceId());
        sanitizedRequest.put("newInvoiceCode", newInvoice.getInvoiceCode());
        sanitizedRequest.put("invoiceSymbol", symbol);
        sanitizedRequest.put("agreementDocNo", notice.getAgreementDocNo());
        sanitizedRequest.put("legalReferenceText", notice.getLegalReferenceText());
        sanitizedRequest.put("totalAmount", newInvoice.getTotalAmount());
        sanitizedRequest.put("itemCount", newItems != null ? newItems.size() : 0);

        ExternalAdjustReplaceResponse response = executePost(
                "/api/einvoices/adjust-replace", sanitizedRequest, ExternalAdjustReplaceResponse.class);
        if (response == null || response.providerInvoiceId() == null || response.providerInvoiceId().isBlank()) {
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED,
                    "Nhà cung cấp không trả về mã HĐĐT điều chỉnh/thay thế");
        }

        OffsetDateTime signedAt = response.signedAt() != null ? response.signedAt() : OffsetDateTime.now();
        String resultSymbol = (response.invoiceSymbol() != null && !response.invoiceSymbol().isBlank())
                ? response.invoiceSymbol().trim().toUpperCase()
                : symbol;
        String lookupCode = (response.lookupCode() != null && !response.lookupCode().isBlank())
                ? response.lookupCode().trim()
                : ManualElectronicInvoiceAdapter.generateLookupCode(newInvoice.getInvoiceId());
        TaxAuthorityNoticeStatus taxStatus = parseTaxStatus(response.taxAuthorityStatus(), TaxAuthorityNoticeStatus.SUBMITTED);

        Map<String, Object> sanitizedResponse = new LinkedHashMap<>();
        sanitizedResponse.put("providerCode", effectiveProvider);
        sanitizedResponse.put("providerInvoiceId", response.providerInvoiceId());
        sanitizedResponse.put("invoiceSymbol", resultSymbol);
        sanitizedResponse.put("signedAt", signedAt.toString());
        sanitizedResponse.put("lookupCode", lookupCode);
        sanitizedResponse.put("taxAuthorityStatus", taxStatus.name());
        sanitizedResponse.put("providerReferenceId", response.providerReferenceId());

        return new AdjustReplaceResult(
                effectiveProvider,
                response.providerInvoiceId().trim(),
                resultSymbol,
                signedAt,
                lookupCode,
                taxStatus,
                response.providerReferenceId(),
                sanitizedRequest,
                sanitizedResponse);
    }

    private <T> T executePost(String uri, Map<String, Object> sanitizedPayload, Class<T> responseType) {
        try {
            log.info("Calling external e-invoice provider endpoint={} payloadKeys={}", uri, sanitizedPayload.keySet());
            return restClient.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(sanitizedPayload)
                    .retrieve()
                    .body(responseType);
        } catch (RestClientResponseException ex) {
            log.warn("External e-invoice provider HTTP error on endpoint={} status={}", uri, ex.getStatusCode().value());
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED,
                    "HTTP " + ex.getStatusCode().value());
        } catch (RestClientException ex) {
            log.warn("External e-invoice provider connection error on endpoint={}", uri);
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED,
                    "Không thể kết nối tới cổng HĐĐT");
        }
    }

    private String resolveProvider(String requested) {
        if (requested != null && !requested.isBlank() && !"MANUAL".equalsIgnoreCase(requested.trim())) {
            return requested.trim().toUpperCase();
        }
        return configuredProviderCode;
    }

    private static TaxAuthorityNoticeStatus parseTaxStatus(String raw, TaxAuthorityNoticeStatus fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return TaxAuthorityNoticeStatus.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ExternalIssueResponse(
            String providerCode,
            String providerInvoiceId,
            String invoiceSymbol,
            OffsetDateTime signedAt,
            String lookupCode
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ExternalNoticeResponse(
            String taxAuthorityStatus,
            String providerReferenceId,
            OffsetDateTime processedAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ExternalAdjustReplaceResponse(
            String providerInvoiceId,
            String invoiceSymbol,
            OffsetDateTime signedAt,
            String lookupCode,
            String taxAuthorityStatus,
            String providerReferenceId
    ) {
    }
}
