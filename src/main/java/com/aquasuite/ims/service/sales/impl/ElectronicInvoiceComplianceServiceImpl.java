package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.dto.sales.request.AdjustOrReplaceEInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.CreateNotice04SsRequest;
import com.aquasuite.ims.dto.sales.request.IssueElectronicInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.LinkElectronicInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.SendElectronicInvoiceEmailRequest;
import com.aquasuite.ims.dto.sales.response.EInvoiceComplianceHistoryResponse;
import com.aquasuite.ims.dto.sales.response.EInvoiceErrorNoticeResponse;
import com.aquasuite.ims.dto.sales.response.EInvoiceIntegrationLogResponse;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceResponse;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.entity.sales.EInvoiceErrorNotice;
import com.aquasuite.ims.entity.sales.EInvoiceIntegrationLog;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderModificationRequest;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.crm.CustomerType;
import com.aquasuite.ims.enums.sales.EInvoiceActionType;
import com.aquasuite.ims.enums.sales.EInvoiceErrorCategory;
import com.aquasuite.ims.enums.sales.SalesInvoiceStatus;
import com.aquasuite.ims.enums.sales.TaxAuthorityNoticeStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.sales.EInvoiceErrorCode;
import com.aquasuite.ims.exception.sales.OrderModificationErrorCode;
import com.aquasuite.ims.exception.sales.SalesErrorCode;
import com.aquasuite.ims.integration.sales.ConfigurableElectronicInvoiceAdapter;
import com.aquasuite.ims.integration.sales.EInvoiceEmailNotificationPort;
import com.aquasuite.ims.integration.sales.ElectronicInvoiceProviderAdapter;
import com.aquasuite.ims.integration.sales.ManualElectronicInvoiceAdapter;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.repository.sales.EInvoiceErrorNoticeRepository;
import com.aquasuite.ims.repository.sales.EInvoiceIntegrationLogRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceItemRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.sales.ElectronicInvoiceComplianceService;
import com.aquasuite.ims.service.sales.SalesInvoiceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Triển khai UC-28: Phát hành HĐĐT qua Provider Adapter, gửi email thông báo HĐĐT,
 * lập Thông báo 04/SS-HĐĐT và lập Hóa đơn Điều chỉnh / Thay thế chuẩn Nghị định 70/2025/NĐ-CP & TT 32/2025/TT-BTC.
 */
@Slf4j
@Service
public class ElectronicInvoiceComplianceServiceImpl implements ElectronicInvoiceComplianceService {

    private static final String ACTION_ISSUE_EINVOICE = "ISSUE_EINVOICE";
    private static final String ACTION_NOTICE_04_SS = "NOTICE_04_SS";
    private static final String ACTION_SEND_EMAIL = "SEND_EMAIL";
    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final String STATUS_FAILED = "FAILED";
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_VN_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter YEAR_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyyMM");
    private static final Pattern SIMPLE_EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final SalesInvoiceRepository salesInvoiceRepository;
    private final SalesInvoiceItemRepository salesInvoiceItemRepository;
    private final EInvoiceErrorNoticeRepository errorNoticeRepository;
    private final EInvoiceIntegrationLogRepository integrationLogRepository;
    private final OrderRepository orderRepository;
    private final OrderModificationRequestRepository orderModificationRequestRepository;
    private final CustomerRepository customerRepository;
    private final IamQueryService iamQueryService;
    private final SalesInvoiceService salesInvoiceService;
    private final ManualElectronicInvoiceAdapter manualAdapter;
    private final ConfigurableElectronicInvoiceAdapter configurableAdapter;
    private final EInvoiceEmailNotificationPort emailNotificationPort;
    private final String defaultProviderCode;

    @Autowired
    public ElectronicInvoiceComplianceServiceImpl(
            SalesInvoiceRepository salesInvoiceRepository,
            SalesInvoiceItemRepository salesInvoiceItemRepository,
            EInvoiceErrorNoticeRepository errorNoticeRepository,
            EInvoiceIntegrationLogRepository integrationLogRepository,
            OrderRepository orderRepository,
            OrderModificationRequestRepository orderModificationRequestRepository,
            CustomerRepository customerRepository,
            IamQueryService iamQueryService,
            SalesInvoiceService salesInvoiceService,
            ManualElectronicInvoiceAdapter manualAdapter,
            ConfigurableElectronicInvoiceAdapter configurableAdapter,
            EInvoiceEmailNotificationPort emailNotificationPort,
            @Value("${aquasuite.einvoice.provider:MANUAL}") String defaultProviderCode) {
        this.salesInvoiceRepository = salesInvoiceRepository;
        this.salesInvoiceItemRepository = salesInvoiceItemRepository;
        this.errorNoticeRepository = errorNoticeRepository;
        this.integrationLogRepository = integrationLogRepository;
        this.orderRepository = orderRepository;
        this.orderModificationRequestRepository = orderModificationRequestRepository;
        this.customerRepository = customerRepository;
        this.iamQueryService = iamQueryService;
        this.salesInvoiceService = salesInvoiceService;
        this.manualAdapter = manualAdapter;
        this.configurableAdapter = configurableAdapter;
        this.emailNotificationPort = emailNotificationPort;
        this.defaultProviderCode = defaultProviderCode != null && !defaultProviderCode.isBlank()
                ? defaultProviderCode.trim().toUpperCase()
                : "MANUAL";
    }

    @Override
    @Transactional(noRollbackFor = AppException.class)
    public SalesInvoiceResponse issueElectronicInvoice(UUID invoiceId, IssueElectronicInvoiceRequest request) {
        UUID orderId = salesInvoiceRepository.findOrderIdByInvoiceId(invoiceId)
                .orElseThrow(() -> new AppException(SalesErrorCode.INVOICE_NOT_FOUND, invoiceId));
        orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(SalesErrorCode.ORDER_NOT_FOUND));
        SalesInvoice invoice = salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)
                .orElseThrow(() -> new AppException(SalesErrorCode.INVOICE_NOT_FOUND, invoiceId));
        if (!orderId.equals(invoice.getOrderId())) throw new AppException(SalesErrorCode.ORDER_NOT_FOUND);

        if (!isOperationalIssued(invoice)) {
            throw new AppException(EInvoiceErrorCode.INVOICE_NOT_ISSUED_FOR_EINVOICE);
        }

        UUID idempotencyKey = request != null ? request.idempotencyKey() : null;
        if (idempotencyKey != null) {
            Optional<EInvoiceIntegrationLog> replayLog = integrationLogRepository
                    .findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                            invoiceId, ACTION_ISSUE_EINVOICE, idempotencyKey, STATUS_SUCCESS);
            if (replayLog.isPresent()) {
                log.info("Idempotent replay for ISSUE_EINVOICE invoiceId={} idempotencyKey={}", invoiceId, idempotencyKey);
                return salesInvoiceService.getInvoiceDetail(invoiceId);
            }
        }

        if (hasSignedEInvoice(invoice)) {
            throw new AppException(EInvoiceErrorCode.EINVOICE_ALREADY_ISSUED);
        }

        if (!"ADJUSTMENT".equalsIgnoreCase(invoice.getInvoiceType())
                && !"REPLACEMENT".equalsIgnoreCase(invoice.getInvoiceType())) {
            if (orderModificationRequestRepository.existsByOrderIdAndRequestStatusInAndRequestTypeIn(
                    invoice.getOrderId(),
                    List.of(com.aquasuite.ims.enums.sales.OrderModificationRequestStatus.PENDING_REVIEW,
                            com.aquasuite.ims.enums.sales.OrderModificationRequestStatus.PENDING_CANCEL),
                    List.of(com.aquasuite.ims.enums.sales.OrderModificationRequestType.ITEM_CHANGE,
                            com.aquasuite.ims.enums.sales.OrderModificationRequestType.FULL_CANCELLATION))) {
                throw new AppException(SalesErrorCode.INVOICE_MODIFICATION_BLOCKED_BY_UC26);
            }
        }

        List<SalesInvoiceItem> items = salesInvoiceItemRepository.findByInvoiceIdOrderByInvoiceItemIdAsc(invoiceId);
        if (items.isEmpty()) {
            throw new AppException(SalesErrorCode.INVOICE_ITEMS_EMPTY);
        }

        UUID actorId = resolveCurrentActorId(invoice.getCreatedBy());
        String requestedProvider = resolveRequestedProvider(request != null ? request.providerCode() : null);
        String requestedSymbol = trimToNull(request != null ? request.invoiceSymbol() : null);
        Boolean useExternalApi = request != null ? request.useExternalApi() : null;

        ElectronicInvoiceProviderAdapter adapter;
        ElectronicInvoiceProviderAdapter.IssueResult issueResult;
        try {
            adapter = selectAdapter(requestedProvider, useExternalApi);
            SalesInvoice invoiceSnapshot = snapshotWithProvider(invoice, requestedProvider, requestedSymbol);
            issueResult = adapter.issueInvoice(invoiceSnapshot, items, requestedSymbol);
        } catch (AppException ex) {
            saveFailedLog(invoiceId, idempotencyKey, requestedProvider, ACTION_ISSUE_EINVOICE,
                    buildIssueRequestSummary(invoice, requestedProvider, requestedSymbol, useExternalApi),
                    ex.getMessage(), actorId);
            throw ex;
        } catch (Exception ex) {
            saveFailedLog(invoiceId, idempotencyKey, requestedProvider, ACTION_ISSUE_EINVOICE,
                    buildIssueRequestSummary(invoice, requestedProvider, requestedSymbol, useExternalApi),
                    ex.getMessage(), actorId);
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED, ex.getMessage());
        }

        String effectiveProvider = resolvePersistedProvider(adapter, requestedProvider, issueResult.providerCode());
        String effectiveSymbol = trimToNull(issueResult.invoiceSymbol()) != null
                ? issueResult.invoiceSymbol().trim().toUpperCase()
                : (requestedSymbol != null ? requestedSymbol.toUpperCase() : ManualElectronicInvoiceAdapter.DEFAULT_INVOICE_SYMBOL);
        OffsetDateTime signedAt = issueResult.signedAt() != null ? issueResult.signedAt() : OffsetDateTime.now();

        SalesInvoiceResponse response = salesInvoiceService.linkElectronicInvoice(
                invoiceId,
                new LinkElectronicInvoiceRequest(
                        effectiveProvider,
                        issueResult.providerInvoiceId(),
                        effectiveSymbol,
                        signedAt));

        integrationLogRepository.saveAndFlush(EInvoiceIntegrationLog.builder()
                .logId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .idempotencyKey(idempotencyKey)
                .providerCode(effectiveProvider)
                .actionName(ACTION_ISSUE_EINVOICE)
                .requestSummary(issueResult.sanitizedRequestSummary())
                .responseSummary(issueResult.sanitizedResponseSummary())
                .status(STATUS_SUCCESS)
                .actorId(actorId)
                .build());

        log.info("Issued electronic invoice {} (provider={}, eInvoiceNo={}, symbol={})",
                invoice.getInvoiceCode(), effectiveProvider, issueResult.providerInvoiceId(), effectiveSymbol);
        return response;
    }

    @Override
    @Transactional(noRollbackFor = AppException.class)
    public EInvoiceIntegrationLogResponse sendElectronicInvoiceEmail(
            UUID invoiceId,
            SendElectronicInvoiceEmailRequest request) {
        SalesInvoice invoice = salesInvoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new AppException(SalesErrorCode.INVOICE_NOT_FOUND, invoiceId));

        if (!hasSignedEInvoice(invoice)) {
            throw new AppException(EInvoiceErrorCode.EINVOICE_NOT_LINKED);
        }

        Customer customer = customerRepository.findById(invoice.getCustomerId()).orElse(null);
        String recipientEmail = trimToNull(request != null ? request.recipientEmail() : null);
        if (recipientEmail == null && customer != null) {
            recipientEmail = trimToNull(customer.getEmail());
        }
        if (recipientEmail == null || !SIMPLE_EMAIL_PATTERN.matcher(recipientEmail).matches()) {
            throw new AppException(EInvoiceErrorCode.CUSTOMER_EMAIL_MISSING);
        }

        String customerName = customer != null && trimToNull(customer.getCustomerName()) != null
                ? customer.getCustomerName().trim()
                : "Quý khách";
        String lookupCode = ManualElectronicInvoiceAdapter.generateLookupCode(invoice.getInvoiceId());
        String legalReferenceText = resolveLegalReferenceIfAdjustedOrReplaced(invoice);
        String customMessage = trimToNull(request != null ? request.customMessage() : null);
        String providerCode = trimToNull(invoice.getProviderCode()) != null
                ? invoice.getProviderCode().trim()
                : ManualElectronicInvoiceAdapter.PROVIDER_CODE;
        UUID actorId = resolveCurrentActorId(invoice.getCreatedBy());

        Map<String, Object> reqSummary = new LinkedHashMap<>();
        reqSummary.put("recipientEmail", recipientEmail);
        reqSummary.put("invoiceCode", invoice.getInvoiceCode());
        reqSummary.put("providerInvoiceId", invoice.getProviderInvoiceId());
        reqSummary.put("invoiceSymbol", invoice.getInvoiceSymbol());
        reqSummary.put("lookupCode", lookupCode);

        EInvoiceEmailNotificationPort.EInvoiceEmailPayload payload =
                new EInvoiceEmailNotificationPort.EInvoiceEmailPayload(
                        recipientEmail,
                        customerName,
                        invoice.getInvoiceCode(),
                        invoice.getProviderInvoiceId(),
                        invoice.getInvoiceSymbol(),
                        invoice.getSignedAt() != null ? invoice.getSignedAt() : invoice.getIssueDate(),
                        invoice.getTotalAmount(),
                        lookupCode,
                        providerCode,
                        legalReferenceText,
                        customMessage);

        try {
            emailNotificationPort.sendEInvoiceNotification(payload);
        } catch (AppException ex) {
            saveFailedLog(invoiceId, null, providerCode, ACTION_SEND_EMAIL, reqSummary, ex.getMessage(), actorId);
            throw ex;
        } catch (Exception ex) {
            saveFailedLog(invoiceId, null, providerCode, ACTION_SEND_EMAIL, reqSummary, ex.getMessage(), actorId);
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED,
                    "Không thể gửi email HĐĐT: " + ex.getMessage());
        }

        Map<String, Object> resSummary = new LinkedHashMap<>();
        resSummary.put("sentTo", recipientEmail);
        resSummary.put("lookupCode", lookupCode);
        resSummary.put("sentAt", OffsetDateTime.now().toString());

        EInvoiceIntegrationLog savedLog = integrationLogRepository.saveAndFlush(EInvoiceIntegrationLog.builder()
                .logId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .providerCode(providerCode)
                .actionName(ACTION_SEND_EMAIL)
                .requestSummary(reqSummary)
                .responseSummary(resSummary)
                .status(STATUS_SUCCESS)
                .actorId(actorId)
                .build());

        return toLogResponse(savedLog);
    }

    @Override
    @Transactional(noRollbackFor = AppException.class)
    public EInvoiceErrorNoticeResponse submitNotice04Ss(UUID invoiceId, CreateNotice04SsRequest request) {
        if (request == null || request.errorCategory() != EInvoiceErrorCategory.BUYER_NAME_ADDRESS) {
            throw new AppException(EInvoiceErrorCode.NOTICE_04SS_ONLY_FOR_NAME_ADDRESS);
        }

        SalesInvoice invoice = salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)
                .orElseThrow(() -> new AppException(SalesErrorCode.INVOICE_NOT_FOUND, invoiceId));

        if (!hasSignedEInvoice(invoice)) {
            throw new AppException(EInvoiceErrorCode.EINVOICE_NOT_LINKED);
        }

        UUID idempotencyKey = request.idempotencyKey();
        if (idempotencyKey != null) {
            Optional<EInvoiceIntegrationLog> replayLog = integrationLogRepository
                    .findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                            invoiceId, ACTION_NOTICE_04_SS, idempotencyKey, STATUS_SUCCESS);
            if (replayLog.isPresent()) {
                Optional<EInvoiceErrorNotice> existing = resolveNoticeFromLog(replayLog.get(), invoiceId, EInvoiceActionType.NOTICE_04_SS);
                if (existing.isPresent()) {
                    return toNoticeResponse(existing.get(), invoice.getInvoiceCode(), null);
                }
            }
        }

        validateModificationRequestLink(request.modificationRequestId(), invoice.getOrderId());

        UUID actorId = resolveCurrentActorId(invoice.getCreatedBy());
        UUID noticeId = UUID.randomUUID();
        String noticeCode = buildNoticeCode("TB04", noticeId);
        String symbol = trimToNull(invoice.getInvoiceSymbol()) != null
                ? invoice.getInvoiceSymbol().trim()
                : ManualElectronicInvoiceAdapter.DEFAULT_INVOICE_SYMBOL;
        String dateStr = formatDateVn(invoice.getSignedAt() != null ? invoice.getSignedAt() : invoice.getIssueDate());

        String legalReferenceText = String.format(
                "Thông báo hóa đơn điện tử có sai sót (Mẫu số 04/SS-HĐĐT - Phụ lục IA Nghị định 70/2025/NĐ-CP) "
                        + "cho hóa đơn ký hiệu %s số %s ngày %s — Sai tên/địa chỉ người mua, không phải lập lại hóa đơn.",
                symbol, invoice.getProviderInvoiceId().trim(), dateStr);

        StringBuilder fullReason = new StringBuilder(request.errorReason().trim());
        String correctedName = trimToNull(request.correctedBuyerName());
        String correctedAddress = trimToNull(request.correctedBuyerAddress());
        if (correctedName != null || correctedAddress != null) {
            fullReason.append(" [Đính chính:");
            if (correctedName != null) {
                fullReason.append(" Tên=\"").append(correctedName).append("\"");
            }
            if (correctedAddress != null) {
                fullReason.append(" Địa chỉ=\"").append(correctedAddress).append("\"");
            }
            fullReason.append("]");
        }

        EInvoiceErrorNotice notice = EInvoiceErrorNotice.builder()
                .noticeId(noticeId)
                .noticeCode(noticeCode)
                .originalInvoiceId(invoiceId)
                .modificationRequestId(request.modificationRequestId())
                .actionType(EInvoiceActionType.NOTICE_04_SS)
                .errorCategory(EInvoiceErrorCategory.BUYER_NAME_ADDRESS)
                .legalReferenceText(legalReferenceText)
                .errorReason(fullReason.toString())
                .taxAuthorityStatus(TaxAuthorityNoticeStatus.SUBMITTED)
                .createdBy(actorId)
                .build();

        ElectronicInvoiceProviderAdapter adapter = selectAdapterForExistingInvoice(invoice);
        ElectronicInvoiceProviderAdapter.Notice04SsResult result;
        try {
            result = adapter.submitNotice04Ss(invoice, notice);
        } catch (AppException ex) {
            saveFailedLog(invoiceId, idempotencyKey, resolveInvoiceProvider(invoice), ACTION_NOTICE_04_SS,
                    Map.of("noticeCode", noticeCode, "errorCategory", request.errorCategory().name()),
                    ex.getMessage(), actorId);
            throw ex;
        } catch (Exception ex) {
            saveFailedLog(invoiceId, idempotencyKey, resolveInvoiceProvider(invoice), ACTION_NOTICE_04_SS,
                    Map.of("noticeCode", noticeCode, "errorCategory", request.errorCategory().name()),
                    ex.getMessage(), actorId);
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED, ex.getMessage());
        }

        notice.setTaxAuthorityStatus(result.taxAuthorityStatus() != null
                ? result.taxAuthorityStatus()
                : TaxAuthorityNoticeStatus.SUBMITTED);
        notice.setProviderReferenceId(trimToNull(result.providerReferenceId()));
        EInvoiceErrorNotice savedNotice = errorNoticeRepository.saveAndFlush(notice);

        Map<String, Object> reqSummary = new LinkedHashMap<>(
                result.sanitizedRequestSummary() != null ? result.sanitizedRequestSummary() : Map.of());
        reqSummary.putIfAbsent("noticeCode", noticeCode);
        if (correctedName != null) {
            reqSummary.put("correctedBuyerName", correctedName);
        }
        if (correctedAddress != null) {
            reqSummary.put("correctedBuyerAddress", correctedAddress);
        }

        Map<String, Object> resSummary = new LinkedHashMap<>(
                result.sanitizedResponseSummary() != null ? result.sanitizedResponseSummary() : Map.of());
        resSummary.put("noticeId", savedNotice.getNoticeId().toString());
        resSummary.put("noticeCode", savedNotice.getNoticeCode());

        integrationLogRepository.saveAndFlush(EInvoiceIntegrationLog.builder()
                .logId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .idempotencyKey(idempotencyKey)
                .providerCode(resolvePersistedProvider(adapter, resolveInvoiceProvider(invoice), result.providerCode()))
                .actionName(ACTION_NOTICE_04_SS)
                .requestSummary(reqSummary)
                .responseSummary(resSummary)
                .status(STATUS_SUCCESS)
                .actorId(actorId)
                .build());

        log.info("Submitted 04/SS-HDDT notice {} for invoice {}", savedNotice.getNoticeCode(), invoice.getInvoiceCode());
        return toNoticeResponse(savedNotice, invoice.getInvoiceCode(), null);
    }

    @Override
    @Transactional(noRollbackFor = AppException.class)
    public EInvoiceErrorNoticeResponse adjustOrReplaceInvoice(UUID invoiceId, AdjustOrReplaceEInvoiceRequest request) {
        if (request == null || request.actionType() == null
                || (request.actionType() != EInvoiceActionType.ADJUSTMENT
                && request.actionType() != EInvoiceActionType.REPLACEMENT)) {
            throw new AppException(EInvoiceErrorCode.INVALID_ADJUSTMENT_ACTION);
        }

        SalesInvoice original = salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)
                .orElseThrow(() -> new AppException(SalesErrorCode.INVOICE_NOT_FOUND, invoiceId));

        if (!hasSignedEInvoice(original)) {
            throw new AppException(EInvoiceErrorCode.EINVOICE_NOT_LINKED);
        }

        UUID idempotencyKey = request.idempotencyKey();
        if (idempotencyKey != null) {
            Optional<EInvoiceIntegrationLog> replayLog = integrationLogRepository
                    .findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                            invoiceId, request.actionType().name(), idempotencyKey, STATUS_SUCCESS);
            if (replayLog.isPresent()) {
                Optional<EInvoiceErrorNotice> existing = resolveNoticeFromLog(replayLog.get(), invoiceId, request.actionType());
                if (existing.isPresent()) {
                    String resCode = existing.get().getResultingInvoiceId() != null
                            ? salesInvoiceRepository.findById(existing.get().getResultingInvoiceId())
                            .map(SalesInvoice::getInvoiceCode).orElse(null)
                            : null;
                    return toNoticeResponse(existing.get(), original.getInvoiceCode(), resCode);
                }
            }
        }

        Customer customer = customerRepository.findById(original.getCustomerId())
                .orElseThrow(() -> new AppException(SalesErrorCode.CUSTOMER_NOT_FOUND));
        boolean hasTaxCode = customer.getTaxCode() != null && !customer.getTaxCode().isBlank();
        boolean isNonRetail = customer.getCustomerType() != null && customer.getCustomerType() != CustomerType.RETAIL;
        String agreementDocNo = trimToNull(request.agreementDocNo());
        if (hasTaxCode || isNonRetail) {
            if (agreementDocNo == null || request.agreementDate() == null) {
                throw new AppException(EInvoiceErrorCode.AGREEMENT_REQUIRED_FOR_B2B_ADJUSTMENT);
            }
        }

        validateModificationRequestLink(request.modificationRequestId(), original.getOrderId());

        UUID actorId = resolveCurrentActorId(original.getCreatedBy());
        String origSymbol = trimToNull(original.getInvoiceSymbol()) != null
                ? original.getInvoiceSymbol().trim()
                : ManualElectronicInvoiceAdapter.DEFAULT_INVOICE_SYMBOL;
        String targetSymbol = trimToNull(request.invoiceSymbol()) != null
                ? request.invoiceSymbol().trim().toUpperCase()
                : origSymbol;
        String origDateStr = formatDateVn(original.getSignedAt() != null ? original.getSignedAt() : original.getIssueDate());
        String legalReferenceText = buildAdjustReplaceLegalReference(
                request.actionType(), origSymbol, original.getProviderInvoiceId().trim(), origDateStr, agreementDocNo);

        AdjustedAmounts amounts = resolveAdjustedAmounts(original, request);

        List<SalesInvoice> orderInvoices = salesInvoiceRepository
                .findByOrderIdOrderByBatchNoAscCreatedAtAsc(original.getOrderId());
        int nextBatchNo = orderInvoices.stream()
                .map(SalesInvoice::getBatchNo)
                .filter(b -> b != null)
                .max(Integer::compareTo)
                .orElse(1) + 1;

        UUID newInvoiceId = UUID.randomUUID();
        String newInvoiceCode = buildResultingInvoiceCode(original.getInvoiceCode(), request.actionType(), newInvoiceId);
        String newBatchName = (request.actionType() == EInvoiceActionType.ADJUSTMENT
                ? "Hóa đơn điều chỉnh của "
                : "Hóa đơn thay thế cho ") + original.getInvoiceCode();
        OffsetDateTime now = OffsetDateTime.now();

        SalesInvoice newInvoice = SalesInvoice.builder()
                .invoiceId(newInvoiceId)
                .invoiceCode(newInvoiceCode)
                .orderId(original.getOrderId())
                .customerId(original.getCustomerId())
                .invoiceType(request.actionType().name())
                .originalInvoiceId(original.getInvoiceId())
                .batchNo(nextBatchNo)
                .batchName(newBatchName)
                .issueDate(now)
                .subtotal(amounts.subtotal())
                .discountAmount(amounts.discountAmount())
                .taxAmount(amounts.taxAmount())
                .totalAmount(amounts.totalAmount())
                .status(SalesInvoiceStatus.ISSUED.name())
                .invoiceSymbol(targetSymbol)
                .providerCode(resolveInvoiceProvider(original))
                .creditTermDays(original.getCreditTermDays())
                .dueDate(original.getDueDate())
                .createdBy(actorId)
                .createdAt(now)
                .issuedBy(actorId)
                .issuedAt(now)
                .note(legalReferenceText)
                .build();

        List<SalesInvoiceItem> originalItems = salesInvoiceItemRepository
                .findByInvoiceIdOrderByInvoiceItemIdAsc(original.getInvoiceId());
        List<SalesInvoiceItem> newItems = copyOrAdjustItems(originalItems, newInvoiceId, request.actionType(), amounts, original);

        UUID noticeId = UUID.randomUUID();
        String noticeCode = buildNoticeCode(
                request.actionType() == EInvoiceActionType.ADJUSTMENT ? "DCSS" : "TTSS",
                noticeId);

        EInvoiceErrorNotice notice = EInvoiceErrorNotice.builder()
                .noticeId(noticeId)
                .noticeCode(noticeCode)
                .originalInvoiceId(original.getInvoiceId())
                .resultingInvoiceId(newInvoiceId)
                .modificationRequestId(request.modificationRequestId())
                .actionType(request.actionType())
                .errorCategory(EInvoiceErrorCategory.TAX_CODE_AMOUNT_ITEMS)
                .agreementDocNo(agreementDocNo)
                .agreementDate(request.agreementDate())
                .agreementFileUrl(trimToNull(request.agreementFileUrl()))
                .legalReferenceText(legalReferenceText)
                .errorReason(request.errorReason().trim())
                .taxAuthorityStatus(TaxAuthorityNoticeStatus.SUBMITTED)
                .createdBy(actorId)
                .build();

        ElectronicInvoiceProviderAdapter adapter = selectAdapterForExistingInvoice(original);
        ElectronicInvoiceProviderAdapter.AdjustReplaceResult adjResult;
        try {
            adjResult = adapter.issueAdjustmentOrReplacement(original, newInvoice, newItems, notice);
        } catch (AppException ex) {
            saveFailedLog(invoiceId, idempotencyKey, resolveInvoiceProvider(original), request.actionType().name(),
                    Map.of("actionType", request.actionType().name(), "agreementDocNo", agreementDocNo != null ? agreementDocNo : ""),
                    ex.getMessage(), actorId);
            throw ex;
        } catch (Exception ex) {
            saveFailedLog(invoiceId, idempotencyKey, resolveInvoiceProvider(original), request.actionType().name(),
                    Map.of("actionType", request.actionType().name(), "agreementDocNo", agreementDocNo != null ? agreementDocNo : ""),
                    ex.getMessage(), actorId);
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED, ex.getMessage());
        }

        String persistedProvider = resolvePersistedProvider(adapter, resolveInvoiceProvider(original), adjResult.providerCode());
        OffsetDateTime signedAt = adjResult.signedAt() != null ? adjResult.signedAt() : OffsetDateTime.now();
        newInvoice.setProviderCode(persistedProvider);
        newInvoice.setProviderInvoiceId(adjResult.providerInvoiceId());
        newInvoice.setInvoiceSymbol(trimToNull(adjResult.invoiceSymbol()) != null
                ? adjResult.invoiceSymbol().trim().toUpperCase()
                : targetSymbol);
        newInvoice.setSignedAt(signedAt);
        newInvoice.setIssueDate(signedAt);
        newInvoice.setIssuedAt(signedAt);

        SalesInvoice savedNewInvoice = salesInvoiceRepository.saveAndFlush(newInvoice);
        if (!newItems.isEmpty()) {
            salesInvoiceItemRepository.saveAllAndFlush(newItems);
        }

        notice.setResultingInvoiceId(savedNewInvoice.getInvoiceId());
        notice.setTaxAuthorityStatus(adjResult.taxAuthorityStatus() != null
                ? adjResult.taxAuthorityStatus()
                : TaxAuthorityNoticeStatus.SUBMITTED);
        notice.setProviderReferenceId(trimToNull(adjResult.providerReferenceId()));
        EInvoiceErrorNotice savedNotice = errorNoticeRepository.saveAndFlush(notice);

        Map<String, Object> resSummary = new LinkedHashMap<>(
                adjResult.sanitizedResponseSummary() != null ? adjResult.sanitizedResponseSummary() : Map.of());
        resSummary.put("noticeId", savedNotice.getNoticeId().toString());
        resSummary.put("noticeCode", savedNotice.getNoticeCode());
        resSummary.put("resultingInvoiceId", savedNewInvoice.getInvoiceId().toString());
        resSummary.put("resultingInvoiceCode", savedNewInvoice.getInvoiceCode());

        integrationLogRepository.saveAndFlush(EInvoiceIntegrationLog.builder()
                .logId(UUID.randomUUID())
                .invoiceId(original.getInvoiceId())
                .idempotencyKey(idempotencyKey)
                .providerCode(persistedProvider)
                .actionName(request.actionType().name())
                .requestSummary(adjResult.sanitizedRequestSummary())
                .responseSummary(resSummary)
                .status(STATUS_SUCCESS)
                .actorId(actorId)
                .build());

        log.info("Created {} invoice {} (eInvoiceNo={}) replacing/adjusting {}",
                request.actionType(), savedNewInvoice.getInvoiceCode(),
                savedNewInvoice.getProviderInvoiceId(), original.getInvoiceCode());
        return toNoticeResponse(savedNotice, original.getInvoiceCode(), savedNewInvoice.getInvoiceCode());
    }

    @Override
    @Transactional(readOnly = true)
    public EInvoiceComplianceHistoryResponse getComplianceHistory(UUID invoiceId) {
        SalesInvoice invoice = salesInvoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new AppException(SalesErrorCode.INVOICE_NOT_FOUND, invoiceId));
        String orderCode = orderRepository.findById(invoice.getOrderId())
                .map(Order::getOrderCode)
                .orElse(null);

        boolean signed = hasSignedEInvoice(invoice);
        boolean canCancelDraft = SalesInvoiceStatus.DRAFT.name().equalsIgnoreCase(invoice.getStatus()) && !signed;

        List<EInvoiceErrorNotice> asOriginal = errorNoticeRepository.findByOriginalInvoiceIdOrderByCreatedAtDesc(invoiceId);
        List<EInvoiceErrorNotice> asResulting = errorNoticeRepository.findByResultingInvoiceIdOrderByCreatedAtDesc(invoiceId);

        Map<UUID, EInvoiceErrorNotice> uniqueNotices = new LinkedHashMap<>();
        for (EInvoiceErrorNotice notice : asOriginal) {
            uniqueNotices.put(notice.getNoticeId(), notice);
        }
        for (EInvoiceErrorNotice notice : asResulting) {
            uniqueNotices.putIfAbsent(notice.getNoticeId(), notice);
        }
        List<EInvoiceErrorNotice> mergedNotices = uniqueNotices.values().stream()
                .sorted(Comparator.comparing(EInvoiceErrorNotice::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        Set<UUID> relatedInvoiceIds = new LinkedHashSet<>();
        if (invoice.getOriginalInvoiceId() != null) {
            relatedInvoiceIds.add(invoice.getOriginalInvoiceId());
        }
        for (EInvoiceErrorNotice notice : mergedNotices) {
            if (notice.getOriginalInvoiceId() != null) {
                relatedInvoiceIds.add(notice.getOriginalInvoiceId());
            }
            if (notice.getResultingInvoiceId() != null) {
                relatedInvoiceIds.add(notice.getResultingInvoiceId());
            }
        }

        List<SalesInvoice> orderInvoices = salesInvoiceRepository
                .findByOrderIdOrderByBatchNoAscCreatedAtAsc(invoice.getOrderId());
        Set<UUID> resultingIds = new LinkedHashSet<>();
        for (EInvoiceErrorNotice notice : asOriginal) {
            if (notice.getResultingInvoiceId() != null) {
                resultingIds.add(notice.getResultingInvoiceId());
                relatedInvoiceIds.add(notice.getResultingInvoiceId());
            }
        }
        for (SalesInvoice candidate : orderInvoices) {
            if (invoiceId.equals(candidate.getOriginalInvoiceId())) {
                resultingIds.add(candidate.getInvoiceId());
                relatedInvoiceIds.add(candidate.getInvoiceId());
            }
        }

        Map<UUID, SalesInvoice> relatedInvoiceMap = new HashMap<>();
        relatedInvoiceMap.put(invoice.getInvoiceId(), invoice);
        if (!relatedInvoiceIds.isEmpty()) {
            salesInvoiceRepository.findByInvoiceIdIn(relatedInvoiceIds)
                    .forEach(inv -> relatedInvoiceMap.put(inv.getInvoiceId(), inv));
        }

        String originalInvoiceCode = invoice.getOriginalInvoiceId() != null
                && relatedInvoiceMap.containsKey(invoice.getOriginalInvoiceId())
                ? relatedInvoiceMap.get(invoice.getOriginalInvoiceId()).getInvoiceCode()
                : null;

        List<EInvoiceComplianceHistoryResponse.LinkedResultingInvoiceSummary> resultingSummaries = resultingIds.stream()
                .map(relatedInvoiceMap::get)
                .filter(inv -> inv != null)
                .sorted(Comparator.comparing(SalesInvoice::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(inv -> new EInvoiceComplianceHistoryResponse.LinkedResultingInvoiceSummary(
                        inv.getInvoiceId(),
                        inv.getInvoiceCode(),
                        inv.getInvoiceType(),
                        inv.getStatus(),
                        inv.getInvoiceSymbol(),
                        inv.getProviderInvoiceId(),
                        inv.getSignedAt(),
                        inv.getTotalAmount()))
                .toList();

        List<String> resultingCodes = resultingSummaries.stream()
                .map(EInvoiceComplianceHistoryResponse.LinkedResultingInvoiceSummary::invoiceCode)
                .toList();

        List<EInvoiceErrorNoticeResponse> noticeResponses = mergedNotices.stream()
                .map(n -> toNoticeResponse(
                        n,
                        n.getOriginalInvoiceId() != null && relatedInvoiceMap.containsKey(n.getOriginalInvoiceId())
                                ? relatedInvoiceMap.get(n.getOriginalInvoiceId()).getInvoiceCode()
                                : null,
                        n.getResultingInvoiceId() != null && relatedInvoiceMap.containsKey(n.getResultingInvoiceId())
                                ? relatedInvoiceMap.get(n.getResultingInvoiceId()).getInvoiceCode()
                                : null))
                .toList();

        List<EInvoiceIntegrationLogResponse> logResponses = integrationLogRepository
                .findByInvoiceIdOrderByCreatedAtDesc(invoiceId)
                .stream()
                .map(this::toLogResponse)
                .toList();

        return new EInvoiceComplianceHistoryResponse(
                invoice.getInvoiceId(),
                invoice.getInvoiceCode(),
                invoice.getOrderId(),
                orderCode,
                invoice.getInvoiceType(),
                invoice.getStatus(),
                invoice.getInvoiceSymbol(),
                invoice.getProviderCode(),
                invoice.getProviderInvoiceId(),
                invoice.getSignedAt(),
                invoice.getSubtotal(),
                invoice.getDiscountAmount(),
                invoice.getTaxAmount(),
                invoice.getTotalAmount(),
                invoice.getNote(),
                canCancelDraft,
                signed,
                invoice.getOriginalInvoiceId(),
                originalInvoiceCode,
                resultingCodes,
                resultingSummaries,
                noticeResponses,
                logResponses);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EInvoiceErrorNoticeResponse> getNoticesByModificationRequest(UUID modificationRequestId) {
        List<EInvoiceErrorNotice> notices = errorNoticeRepository
                .findByModificationRequestIdOrderByCreatedAtDesc(modificationRequestId);
        if (notices.isEmpty()) {
            return List.of();
        }
        Set<UUID> invoiceIds = new LinkedHashSet<>();
        for (EInvoiceErrorNotice notice : notices) {
            if (notice.getOriginalInvoiceId() != null) {
                invoiceIds.add(notice.getOriginalInvoiceId());
            }
            if (notice.getResultingInvoiceId() != null) {
                invoiceIds.add(notice.getResultingInvoiceId());
            }
        }
        Map<UUID, String> invoiceCodeMap = new HashMap<>();
        if (!invoiceIds.isEmpty()) {
            salesInvoiceRepository.findByInvoiceIdIn(invoiceIds)
                    .forEach(inv -> invoiceCodeMap.put(inv.getInvoiceId(), inv.getInvoiceCode()));
        }
        return notices.stream()
                .map(n -> toNoticeResponse(
                        n,
                        invoiceCodeMap.get(n.getOriginalInvoiceId()),
                        invoiceCodeMap.get(n.getResultingInvoiceId())))
                .toList();
    }

    // =========================================================================
    // PRIVATE HELPERS
    // =========================================================================

    private ElectronicInvoiceProviderAdapter selectAdapter(String requestedProvider, Boolean useExternalApi) {
        if (Boolean.TRUE.equals(useExternalApi)) {
            configurableAdapter.validateConfigured(true);
            return configurableAdapter;
        }
        if (Boolean.FALSE.equals(useExternalApi)) {
            return manualAdapter;
        }
        boolean isManualRequested = "MANUAL".equalsIgnoreCase(requestedProvider)
                || ManualElectronicInvoiceAdapter.PROVIDER_CODE.equalsIgnoreCase(requestedProvider);
        if (!isManualRequested && configurableAdapter.isConfigured()) {
            return configurableAdapter;
        }
        return manualAdapter;
    }

    private ElectronicInvoiceProviderAdapter selectAdapterForExistingInvoice(SalesInvoice invoice) {
        String provider = resolveInvoiceProvider(invoice);
        boolean isSandbox = "MANUAL".equalsIgnoreCase(provider)
                || ManualElectronicInvoiceAdapter.PROVIDER_CODE.equalsIgnoreCase(provider);
        if (!isSandbox && configurableAdapter.isConfigured()) {
            return configurableAdapter;
        }
        return manualAdapter;
    }

    private String resolveRequestedProvider(String requestedProviderCode) {
        String trimmed = trimToNull(requestedProviderCode);
        return trimmed != null ? trimmed.toUpperCase() : defaultProviderCode;
    }

    private String resolveInvoiceProvider(SalesInvoice invoice) {
        String trimmed = trimToNull(invoice.getProviderCode());
        return trimmed != null ? trimmed.toUpperCase() : defaultProviderCode;
    }

    private static String resolvePersistedProvider(
            ElectronicInvoiceProviderAdapter adapter,
            String requestedProvider,
            String adapterReturnedProvider) {
        if (adapter instanceof ManualElectronicInvoiceAdapter
                && requestedProvider != null
                && !"MANUAL".equalsIgnoreCase(requestedProvider)
                && !ManualElectronicInvoiceAdapter.PROVIDER_CODE.equalsIgnoreCase(requestedProvider)) {
            return requestedProvider.toUpperCase();
        }
        if (adapterReturnedProvider != null && !adapterReturnedProvider.isBlank()) {
            return adapterReturnedProvider.trim().toUpperCase();
        }
        return adapter.providerCode();
    }

    private static SalesInvoice snapshotWithProvider(
            SalesInvoice invoice,
            String requestedProvider,
            String requestedSymbol) {
        return SalesInvoice.builder()
                .invoiceId(invoice.getInvoiceId())
                .invoiceCode(invoice.getInvoiceCode())
                .orderId(invoice.getOrderId())
                .customerId(invoice.getCustomerId())
                .invoiceType(invoice.getInvoiceType())
                .issueDate(invoice.getIssueDate())
                .subtotal(invoice.getSubtotal())
                .discountAmount(invoice.getDiscountAmount())
                .taxAmount(invoice.getTaxAmount())
                .totalAmount(invoice.getTotalAmount())
                .status(invoice.getStatus())
                .createdBy(invoice.getCreatedBy())
                .createdAt(invoice.getCreatedAt())
                .invoiceSymbol(requestedSymbol != null ? requestedSymbol.toUpperCase() : invoice.getInvoiceSymbol())
                .providerCode(requestedProvider)
                .providerInvoiceId(invoice.getProviderInvoiceId())
                .signedAt(invoice.getSignedAt())
                .creditTermDays(invoice.getCreditTermDays())
                .dueDate(invoice.getDueDate())
                .originalInvoiceId(invoice.getOriginalInvoiceId())
                .batchNo(invoice.getBatchNo())
                .batchName(invoice.getBatchName())
                .note(invoice.getNote())
                .build();
    }

    private void validateModificationRequestLink(UUID modificationRequestId, UUID expectedOrderId) {
        if (modificationRequestId == null) {
            return;
        }
        OrderModificationRequest modReq = orderModificationRequestRepository.findById(modificationRequestId)
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.REQUEST_NOT_FOUND));
        if (!expectedOrderId.equals(modReq.getOrderId())) {
            throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
        }
    }

    private Optional<EInvoiceErrorNotice> resolveNoticeFromLog(
            EInvoiceIntegrationLog logEntry,
            UUID originalInvoiceId,
            EInvoiceActionType expectedAction) {
        if (logEntry.getResponseSummary() != null && logEntry.getResponseSummary().get("noticeId") != null) {
            try {
                UUID noticeId = UUID.fromString(String.valueOf(logEntry.getResponseSummary().get("noticeId")));
                Optional<EInvoiceErrorNotice> found = errorNoticeRepository.findById(noticeId);
                if (found.isPresent()) {
                    return found;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return errorNoticeRepository.findByOriginalInvoiceIdOrderByCreatedAtDesc(originalInvoiceId).stream()
                .filter(n -> n.getActionType() == expectedAction)
                .findFirst();
    }

    private void saveFailedLog(
            UUID invoiceId,
            UUID idempotencyKey,
            String providerCode,
            String actionName,
            Map<String, Object> requestSummary,
            String errorMessage,
            UUID actorId) {
        integrationLogRepository.saveAndFlush(EInvoiceIntegrationLog.builder()
                .logId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .idempotencyKey(idempotencyKey)
                .providerCode(providerCode != null && !providerCode.isBlank() ? providerCode : "UNKNOWN")
                .actionName(actionName)
                .requestSummary(requestSummary)
                .status(STATUS_FAILED)
                .errorMessage(errorMessage)
                .actorId(actorId)
                .build());
    }

    private Map<String, Object> buildIssueRequestSummary(
            SalesInvoice invoice,
            String providerCode,
            String invoiceSymbol,
            Boolean useExternalApi) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("invoiceCode", invoice.getInvoiceCode());
        summary.put("providerCode", providerCode);
        summary.put("invoiceSymbol", invoiceSymbol);
        summary.put("useExternalApi", Boolean.TRUE.equals(useExternalApi));
        return summary;
    }

    private String resolveLegalReferenceIfAdjustedOrReplaced(SalesInvoice invoice) {
        if (EInvoiceActionType.ADJUSTMENT.name().equalsIgnoreCase(invoice.getInvoiceType())
                || EInvoiceActionType.REPLACEMENT.name().equalsIgnoreCase(invoice.getInvoiceType())) {
            return trimToNull(invoice.getNote());
        }
        return errorNoticeRepository.findByResultingInvoiceIdOrderByCreatedAtDesc(invoice.getInvoiceId()).stream()
                .findFirst()
                .map(EInvoiceErrorNotice::getLegalReferenceText)
                .orElse(null);
    }

    private static String buildAdjustReplaceLegalReference(
            EInvoiceActionType actionType,
            String origSymbol,
            String origEInvoiceNo,
            String origDateStr,
            String agreementDocNo) {
        String actionVerb = actionType == EInvoiceActionType.REPLACEMENT ? "Thay thế" : "Điều chỉnh";
        if (agreementDocNo != null && !agreementDocNo.isBlank()) {
            return String.format("%s cho hóa đơn Mẫu số 1 ký hiệu %s số %s ngày %s (Kèm Biên bản thỏa thuận số %s)",
                    actionVerb, origSymbol, origEInvoiceNo, origDateStr, agreementDocNo.trim());
        }
        return String.format("%s cho hóa đơn Mẫu số 1 ký hiệu %s số %s ngày %s",
                actionVerb, origSymbol, origEInvoiceNo, origDateStr);
    }

    private static AdjustedAmounts resolveAdjustedAmounts(
            SalesInvoice original,
            AdjustOrReplaceEInvoiceRequest request) {
        boolean anyOverride = request.adjustedSubtotal() != null
                || request.adjustedDiscountAmount() != null
                || request.adjustedTaxAmount() != null
                || request.adjustedTotalAmount() != null;
        if (!anyOverride) {
            return new AdjustedAmounts(
                    safeAmount(original.getSubtotal()),
                    safeAmount(original.getDiscountAmount()),
                    safeAmount(original.getTaxAmount()),
                    safeAmount(original.getTotalAmount()));
        }
        BigDecimal discount = request.adjustedDiscountAmount() != null
                ? request.adjustedDiscountAmount()
                : BigDecimal.ZERO;
        BigDecimal tax = request.adjustedTaxAmount() != null
                ? request.adjustedTaxAmount()
                : BigDecimal.ZERO;
        BigDecimal subtotal;
        if (request.adjustedSubtotal() != null) {
            subtotal = request.adjustedSubtotal();
        } else if (request.adjustedTotalAmount() != null) {
            subtotal = request.adjustedTotalAmount().add(discount).subtract(tax);
        } else {
            subtotal = safeAmount(original.getSubtotal());
        }
        BigDecimal total = request.adjustedTotalAmount() != null
                ? request.adjustedTotalAmount()
                : subtotal.subtract(discount).add(tax);
        return new AdjustedAmounts(
                subtotal.setScale(2, RoundingMode.HALF_UP),
                discount.setScale(2, RoundingMode.HALF_UP),
                tax.setScale(2, RoundingMode.HALF_UP),
                total.setScale(2, RoundingMode.HALF_UP));
    }

    private static List<SalesInvoiceItem> copyOrAdjustItems(
            List<SalesInvoiceItem> originalItems,
            UUID newInvoiceId,
            EInvoiceActionType actionType,
            AdjustedAmounts amounts,
            SalesInvoice original) {
        if (originalItems == null || originalItems.isEmpty()) {
            return List.of();
        }
        String prefix = actionType == EInvoiceActionType.ADJUSTMENT ? "[Điều chỉnh] " : "[Thay thế] ";
        boolean customSubtotal = amounts.subtotal().compareTo(safeAmount(original.getSubtotal())) != 0;
        List<SalesInvoiceItem> copied = new ArrayList<>(originalItems.size());

        if (actionType == EInvoiceActionType.ADJUSTMENT && customSubtotal && originalItems.size() == 1) {
            SalesInvoiceItem src = originalItems.get(0);
            copied.add(SalesInvoiceItem.builder()
                    .invoiceItemId(UUID.randomUUID())
                    .invoiceId(newInvoiceId)
                    .orderItemId(src.getOrderItemId())
                    .variantId(src.getVariantId())
                    .description(prefix + safeString(src.getDescription()))
                    .quantity(src.getQuantity())
                    .unitPrice(src.getUnitPrice())
                    .discountAmount(amounts.discountAmount())
                    .taxRate(src.getTaxRate())
                    .lineTotal(amounts.subtotal())
                    .build());
            return copied;
        }

        for (SalesInvoiceItem src : originalItems) {
            copied.add(SalesInvoiceItem.builder()
                    .invoiceItemId(UUID.randomUUID())
                    .invoiceId(newInvoiceId)
                    .orderItemId(src.getOrderItemId())
                    .variantId(src.getVariantId())
                    .description(prefix + safeString(src.getDescription()))
                    .quantity(src.getQuantity())
                    .unitPrice(src.getUnitPrice())
                    .discountAmount(src.getDiscountAmount())
                    .taxRate(src.getTaxRate())
                    .lineTotal(src.getLineTotal())
                    .build());
        }
        return copied;
    }

    private static String buildNoticeCode(String prefix, UUID noticeId) {
        String ym = YearMonth.now(VIETNAM_ZONE).format(YEAR_MONTH_FORMATTER);
        String suffix = noticeId.toString().replace("-", "").substring(0, 6).toUpperCase();
        return prefix + "-" + ym + "-" + suffix;
    }

    private static String buildResultingInvoiceCode(String originalCode, EInvoiceActionType actionType, UUID newInvoiceId) {
        String prefix = actionType == EInvoiceActionType.ADJUSTMENT ? "ADJ-" : "REP-";
        String suffix = "-" + newInvoiceId.toString().replace("-", "").substring(0, 4).toUpperCase();
        String candidate = prefix + originalCode + suffix;
        return candidate.length() <= 100 ? candidate : candidate.substring(0, 100);
    }

    private UUID resolveCurrentActorId(UUID fallbackActorId) {
        try {
            UUID current = iamQueryService.getCurrentUserId();
            if (current != null) {
                return current;
            }
        } catch (Exception ex) {
            log.debug("Fallback actorId used in e-invoice compliance flow: {}", ex.getMessage());
        }
        if (fallbackActorId != null) {
            return fallbackActorId;
        }
        throw new AppException(SalesErrorCode.ACTOR_REQUIRED);
    }

    private static boolean isOperationalIssued(SalesInvoice invoice) {
        return SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(invoice.getStatus())
                || "DISPATCHED".equalsIgnoreCase(invoice.getStatus());
    }

    private static boolean hasSignedEInvoice(SalesInvoice invoice) {
        return (invoice.getProviderInvoiceId() != null && !invoice.getProviderInvoiceId().isBlank())
                || invoice.getSignedAt() != null;
    }

    private static String formatDateVn(OffsetDateTime timestamp) {
        OffsetDateTime effective = timestamp != null ? timestamp : OffsetDateTime.now();
        return effective.atZoneSameInstant(VIETNAM_ZONE).format(DATE_VN_FORMATTER);
    }

    private static BigDecimal safeAmount(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private static String safeString(String value) {
        return value != null ? value : "";
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private EInvoiceErrorNoticeResponse toNoticeResponse(
            EInvoiceErrorNotice notice,
            String originalInvoiceCode,
            String resultingInvoiceCode) {
        return new EInvoiceErrorNoticeResponse(
                notice.getNoticeId(),
                notice.getNoticeCode(),
                notice.getOriginalInvoiceId(),
                originalInvoiceCode,
                notice.getResultingInvoiceId(),
                resultingInvoiceCode,
                notice.getModificationRequestId(),
                notice.getActionType(),
                notice.getErrorCategory(),
                notice.getAgreementDocNo(),
                notice.getAgreementDate(),
                notice.getAgreementFileUrl(),
                notice.getLegalReferenceText(),
                notice.getErrorReason(),
                notice.getTaxAuthorityStatus(),
                notice.getProviderReferenceId(),
                notice.getCreatedBy(),
                notice.getCreatedAt(),
                notice.getUpdatedAt());
    }

    private EInvoiceIntegrationLogResponse toLogResponse(EInvoiceIntegrationLog logEntry) {
        return new EInvoiceIntegrationLogResponse(
                logEntry.getLogId(),
                logEntry.getInvoiceId(),
                logEntry.getIdempotencyKey(),
                logEntry.getProviderCode(),
                logEntry.getActionName(),
                logEntry.getRequestSummary(),
                logEntry.getResponseSummary(),
                logEntry.getStatus(),
                logEntry.getErrorMessage(),
                logEntry.getActorId(),
                logEntry.getCreatedAt());
    }

    private record AdjustedAmounts(
            BigDecimal subtotal,
            BigDecimal discountAmount,
            BigDecimal taxAmount,
            BigDecimal totalAmount
    ) {
    }
}
