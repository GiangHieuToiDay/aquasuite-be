package com.aquasuite.ims.service.sales;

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
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.crm.CustomerType;
import com.aquasuite.ims.enums.sales.EInvoiceActionType;
import com.aquasuite.ims.enums.sales.EInvoiceErrorCategory;
import com.aquasuite.ims.enums.sales.SalesInvoiceStatus;
import com.aquasuite.ims.enums.sales.TaxAuthorityNoticeStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.sales.EInvoiceErrorCode;
import com.aquasuite.ims.integration.sales.ConfigurableElectronicInvoiceAdapter;
import com.aquasuite.ims.integration.sales.EInvoiceEmailNotificationPort;
import com.aquasuite.ims.integration.sales.ManualElectronicInvoiceAdapter;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.repository.sales.EInvoiceErrorNoticeRepository;
import com.aquasuite.ims.repository.sales.EInvoiceIntegrationLogRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceItemRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.sales.impl.ElectronicInvoiceComplianceServiceImpl;
import com.aquasuite.ims.service.sales.impl.SalesInvoiceServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ElectronicInvoiceComplianceServiceImplTest {

    @Mock
    private SalesInvoiceRepository salesInvoiceRepository;
    @Mock
    private SalesInvoiceItemRepository salesInvoiceItemRepository;
    @Mock
    private EInvoiceErrorNoticeRepository errorNoticeRepository;
    @Mock
    private EInvoiceIntegrationLogRepository integrationLogRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderModificationRequestRepository orderModificationRequestRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private IamQueryService iamQueryService;
    @Mock
    private SalesInvoiceService salesInvoiceService;
    @Mock
    private EInvoiceEmailNotificationPort emailNotificationPort;

    private ManualElectronicInvoiceAdapter manualAdapter;
    private ConfigurableElectronicInvoiceAdapter unconfiguredExternalAdapter;
    private ElectronicInvoiceComplianceServiceImpl complianceService;

    private UUID actorId;
    private UUID orderId;
    private UUID customerId;
    private UUID invoiceId;

    @BeforeEach
    void setUp() {
        actorId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        orderId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        customerId = UUID.fromString("33333333-3333-3333-3333-333333333333");
        invoiceId = UUID.fromString("44444444-4444-4444-4444-444444444444");

        manualAdapter = new ManualElectronicInvoiceAdapter();
        unconfiguredExternalAdapter = new ConfigurableElectronicInvoiceAdapter(
                RestClient.builder(), "MISA_MEINVOICE", "", "");

        complianceService = new ElectronicInvoiceComplianceServiceImpl(
                salesInvoiceRepository,
                salesInvoiceItemRepository,
                errorNoticeRepository,
                integrationLogRepository,
                orderRepository,
                orderModificationRequestRepository,
                customerRepository,
                iamQueryService,
                salesInvoiceService,
                manualAdapter,
                unconfiguredExternalAdapter,
                emailNotificationPort,
                "MANUAL");

        lenient().when(iamQueryService.getCurrentUserId()).thenReturn(actorId);
        lenient().when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(Order.builder().orderId(orderId).build()));
        lenient().when(salesInvoiceRepository.findOrderIdByInvoiceId(invoiceId)).thenReturn(Optional.of(orderId));
        lenient().when(integrationLogRepository.saveAndFlush(any(EInvoiceIntegrationLog.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(errorNoticeRepository.saveAndFlush(any(EInvoiceErrorNotice.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(salesInvoiceRepository.saveAndFlush(any(SalesInvoice.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(salesInvoiceItemRepository.saveAllAndFlush(anyList()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("1. Decree 70/2025: Rejects cancelling a signed e-invoice with SIGNED_EINVOICE_CANCELLATION_FORBIDDEN (EINV_001)")
    void cancelDraftInvoice_rejectsSignedElectronicInvoiceImmediately() {
        SalesInvoice signedInvoice = SalesInvoice.builder()
                .invoiceId(invoiceId)
                .invoiceCode("INV-SO-2026-0001-B01")
                .orderId(orderId)
                .customerId(customerId)
                .invoiceType("STORE")
                .status(SalesInvoiceStatus.ISSUED.name())
                .providerCode("MISA_MEINVOICE")
                .providerInvoiceId("00001234")
                .invoiceSymbol("1C26TAA")
                .signedAt(OffsetDateTime.now())
                .build();

        SalesInvoiceServiceImpl invoiceService = new SalesInvoiceServiceImpl(
                salesInvoiceRepository, salesInvoiceItemRepository, orderRepository);
        when(salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(signedInvoice));

        assertThatThrownBy(() -> invoiceService.cancelDraftInvoice(invoiceId))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getErrorCode()).isEqualTo(EInvoiceErrorCode.SIGNED_EINVOICE_CANCELLATION_FORBIDDEN);
                    assertThat(appEx.getErrorCode().getCode()).isEqualTo("EINV_001");
                });

        verify(orderRepository, never()).findByIdForUpdate(any());
        verify(salesInvoiceRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("2a. Decree 70/2025: submitNotice04Ss succeeds for BUYER_NAME_ADDRESS and saves notice + log")
    void submitNotice04Ss_succeedsForBuyerNameAddress() {
        OffsetDateTime signedAt = OffsetDateTime.of(2026, 12, 5, 10, 0, 0, 0, ZoneOffset.ofHours(7));
        SalesInvoice signedInvoice = buildSignedInvoice(signedAt);
        UUID idempotencyKey = UUID.randomUUID();

        when(salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(signedInvoice));
        when(integrationLogRepository.findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                invoiceId, "NOTICE_04_SS", idempotencyKey, "SUCCESS")).thenReturn(Optional.empty());

        CreateNotice04SsRequest request = new CreateNotice04SsRequest(
                idempotencyKey,
                EInvoiceErrorCategory.BUYER_NAME_ADDRESS,
                "Công ty TNHH Thiết bị Nước AquaSuite",
                "123 Nguyễn Trãi, Thanh Xuân, Hà Nội",
                "Sai địa chỉ trụ sở người mua trên hóa đơn đã ký",
                null);

        EInvoiceErrorNoticeResponse response = complianceService.submitNotice04Ss(invoiceId, request);

        assertThat(response.noticeCode()).startsWith("TB04-");
        assertThat(response.actionType()).isEqualTo(EInvoiceActionType.NOTICE_04_SS);
        assertThat(response.errorCategory()).isEqualTo(EInvoiceErrorCategory.BUYER_NAME_ADDRESS);
        assertThat(response.taxAuthorityStatus()).isEqualTo(TaxAuthorityNoticeStatus.ACCEPTED);
        assertThat(response.providerReferenceId()).startsWith("CQT-04SS-");
        assertThat(response.legalReferenceText())
                .contains("Mẫu số 04/SS-HĐĐT")
                .contains("1C26TAA")
                .contains("00001234")
                .contains("05/12/2026")
                .contains("không phải lập lại hóa đơn");
        assertThat(response.resultingInvoiceId()).isNull();

        verify(errorNoticeRepository).saveAndFlush(any(EInvoiceErrorNotice.class));
        ArgumentCaptor<EInvoiceIntegrationLog> logCaptor = ArgumentCaptor.forClass(EInvoiceIntegrationLog.class);
        verify(integrationLogRepository).saveAndFlush(logCaptor.capture());
        assertThat(logCaptor.getValue().getActionName()).isEqualTo("NOTICE_04_SS");
        assertThat(logCaptor.getValue().getStatus()).isEqualTo("SUCCESS");
    }

    @Test
    @DisplayName("2b. Decree 70/2025: submitNotice04Ss rejects TAX_CODE_AMOUNT_ITEMS with NOTICE_04SS_ONLY_FOR_NAME_ADDRESS")
    void submitNotice04Ss_rejectsTaxCodeAmountItems() {
        CreateNotice04SsRequest invalidRequest = new CreateNotice04SsRequest(
                UUID.randomUUID(),
                EInvoiceErrorCategory.TAX_CODE_AMOUNT_ITEMS,
                null,
                null,
                "Sai mã số thuế và đơn giá hàng hóa",
                null);

        assertThatThrownBy(() -> complianceService.submitNotice04Ss(invoiceId, invalidRequest))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(EInvoiceErrorCode.NOTICE_04SS_ONLY_FOR_NAME_ADDRESS));

        verify(errorNoticeRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("3a. Decree 70/2025: adjustOrReplaceInvoice enforces written agreement for B2B customer with taxCode")
    void adjustOrReplaceInvoice_requiresAgreementForB2BCustomer() {
        SalesInvoice signedInvoice = buildSignedInvoice(OffsetDateTime.now());
        Customer b2bCustomer = Customer.builder()
                .customerId(customerId)
                .customerCode("CUS-B2B-01")
                .customerName("Công ty Xây dựng Bách Khoa")
                .customerType(CustomerType.CONTRACTOR)
                .taxCode("0101234567")
                .phone("0901234567")
                .build();

        when(salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(signedInvoice));
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(b2bCustomer));

        AdjustOrReplaceEInvoiceRequest missingAgreementReq = new AdjustOrReplaceEInvoiceRequest(
                UUID.randomUUID(),
                EInvoiceActionType.ADJUSTMENT,
                null,
                null,
                null,
                "Điều chỉnh giảm đơn giá theo nghiệm thu thực tế",
                null,
                "1C26TAA",
                new BigDecimal("-500000"),
                BigDecimal.ZERO,
                new BigDecimal("-50000"),
                new BigDecimal("-550000"));

        assertThatThrownBy(() -> complianceService.adjustOrReplaceInvoice(invoiceId, missingAgreementReq))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(EInvoiceErrorCode.AGREEMENT_REQUIRED_FOR_B2B_ADJUSTMENT));

        verify(salesInvoiceRepository, never()).saveAndFlush(any());
        verify(errorNoticeRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("3b. Decree 70/2025: adjustOrReplaceInvoice creates ADJUSTMENT & REPLACEMENT invoices with mandatory Vietnamese legal text")
    void adjustOrReplaceInvoice_succeedsWithLegalReferenceText() {
        OffsetDateTime signedAt = OffsetDateTime.of(2026, 12, 5, 10, 0, 0, 0, ZoneOffset.ofHours(7));
        SalesInvoice signedInvoice = buildSignedInvoice(signedAt);
        Customer b2bCustomer = Customer.builder()
                .customerId(customerId)
                .customerCode("CUS-B2B-01")
                .customerName("Công ty Xây dựng Bách Khoa")
                .customerType(CustomerType.PROJECT_CUSTOMER)
                .taxCode("0101234567")
                .phone("0901234567")
                .build();
        SalesInvoiceItem origItem = SalesInvoiceItem.builder()
                .invoiceItemId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .orderItemId(UUID.randomUUID())
                .variantId(UUID.randomUUID())
                .description("Bồn cầu TOTO 1 khối")
                .quantity(new BigDecimal("2"))
                .unitPrice(new BigDecimal("5000000"))
                .discountAmount(BigDecimal.ZERO)
                .taxRate(new BigDecimal("10.00"))
                .lineTotal(new BigDecimal("10000000"))
                .build();

        when(salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(signedInvoice));
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(b2bCustomer));
        when(salesInvoiceRepository.findByOrderIdOrderByBatchNoAscCreatedAtAsc(orderId)).thenReturn(List.of(signedInvoice));
        when(salesInvoiceItemRepository.findByInvoiceIdOrderByInvoiceItemIdAsc(invoiceId)).thenReturn(List.of(origItem));

        // ADJUSTMENT
        AdjustOrReplaceEInvoiceRequest adjRequest = new AdjustOrReplaceEInvoiceRequest(
                UUID.randomUUID(),
                EInvoiceActionType.ADJUSTMENT,
                "BBTT-2026-01",
                LocalDate.of(2026, 12, 5),
                "https://files.aquasuite.vn/bbtt-2026-01.pdf",
                "Điều chỉnh giảm chiết khấu thương mại bổ sung",
                null,
                "1C26TAA",
                new BigDecimal("-1000000"),
                BigDecimal.ZERO,
                new BigDecimal("-100000"),
                new BigDecimal("-1100000"));

        EInvoiceErrorNoticeResponse adjRes = complianceService.adjustOrReplaceInvoice(invoiceId, adjRequest);

        assertThat(adjRes.actionType()).isEqualTo(EInvoiceActionType.ADJUSTMENT);
        assertThat(adjRes.resultingInvoiceId()).isNotNull();
        assertThat(adjRes.resultingInvoiceCode()).startsWith("ADJ-");
        assertThat(adjRes.legalReferenceText()).isEqualTo(
                "Điều chỉnh cho hóa đơn Mẫu số 1 ký hiệu 1C26TAA số 00001234 ngày 05/12/2026 (Kèm Biên bản thỏa thuận số BBTT-2026-01)");

        ArgumentCaptor<SalesInvoice> savedInvoiceCaptor = ArgumentCaptor.forClass(SalesInvoice.class);
        verify(salesInvoiceRepository).saveAndFlush(savedInvoiceCaptor.capture());
        SalesInvoice createdAdj = savedInvoiceCaptor.getValue();
        assertThat(createdAdj.getInvoiceType()).isEqualTo("ADJUSTMENT");
        assertThat(createdAdj.getOriginalInvoiceId()).isEqualTo(invoiceId);
        assertThat(createdAdj.getStatus()).isEqualTo("ISSUED");
        assertThat(createdAdj.getTotalAmount()).isEqualByComparingTo("-1100000.00");
        assertThat(createdAdj.getProviderInvoiceId()).matches("0000\\d{4}");
        assertThat(createdAdj.getNote()).isEqualTo(adjRes.legalReferenceText());

        // REPLACEMENT
        AdjustOrReplaceEInvoiceRequest repRequest = new AdjustOrReplaceEInvoiceRequest(
                UUID.randomUUID(),
                EInvoiceActionType.REPLACEMENT,
                "BBTT-2026-02",
                LocalDate.of(2026, 12, 5),
                null,
                "Thay thế hóa đơn do sai mã số thuế người mua",
                null,
                "1C26TAA",
                null,
                null,
                null,
                null);

        EInvoiceErrorNoticeResponse repRes = complianceService.adjustOrReplaceInvoice(invoiceId, repRequest);
        assertThat(repRes.actionType()).isEqualTo(EInvoiceActionType.REPLACEMENT);
        assertThat(repRes.resultingInvoiceCode()).startsWith("REP-");
        assertThat(repRes.legalReferenceText()).isEqualTo(
                "Thay thế cho hóa đơn Mẫu số 1 ký hiệu 1C26TAA số 00001234 ngày 05/12/2026 (Kèm Biên bản thỏa thuận số BBTT-2026-02)");
    }

    @Test
    @DisplayName("3c. adjustOrReplaceInvoice rejects NOTICE_04_SS with INVALID_ADJUSTMENT_ACTION")
    void adjustOrReplaceInvoice_rejectsInvalidAction() {
        AdjustOrReplaceEInvoiceRequest badReq = new AdjustOrReplaceEInvoiceRequest(
                UUID.randomUUID(),
                EInvoiceActionType.NOTICE_04_SS,
                null, null, null,
                "Invalid action",
                null, null, null, null, null, null);

        assertThatThrownBy(() -> complianceService.adjustOrReplaceInvoice(invoiceId, badReq))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(EInvoiceErrorCode.INVALID_ADJUSTMENT_ACTION));
    }

    @Test
    @DisplayName("4a. issueElectronicInvoice enforces idempotencyKey replay & logs ISSUE_EINVOICE audit")
    void issueElectronicInvoice_idempotencyAndAuditLog() {
        SalesInvoice issuedInternalInvoice = SalesInvoice.builder()
                .invoiceId(invoiceId)
                .invoiceCode("INV-SO-2026-0001-B01")
                .orderId(orderId)
                .customerId(customerId)
                .invoiceType("STORE")
                .status(SalesInvoiceStatus.ISSUED.name())
                .subtotal(new BigDecimal("10000000"))
                .discountAmount(BigDecimal.ZERO)
                .taxAmount(new BigDecimal("1000000"))
                .totalAmount(new BigDecimal("11000000"))
                .createdBy(actorId)
                .issueDate(OffsetDateTime.now())
                .build();
        SalesInvoiceItem item = SalesInvoiceItem.builder()
                .invoiceItemId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .orderItemId(UUID.randomUUID())
                .variantId(UUID.randomUUID())
                .description("Lavabo")
                .quantity(BigDecimal.ONE)
                .unitPrice(new BigDecimal("10000000"))
                .lineTotal(new BigDecimal("10000000"))
                .build();

        UUID idempotencyKey = UUID.randomUUID();
        IssueElectronicInvoiceRequest request = new IssueElectronicInvoiceRequest(
                idempotencyKey, "MISA_MEINVOICE", "1C26TAA", false);

        SalesInvoiceResponse linkedResponse = SalesInvoiceResponse.builder()
                .invoiceId(invoiceId)
                .invoiceCode("INV-SO-2026-0001-B01")
                .providerCode("MISA_MEINVOICE")
                .providerInvoiceId(ManualElectronicInvoiceAdapter.generateDeterministicEInvoiceNo(invoiceId))
                .invoiceSymbol("1C26TAA")
                .signedAt(OffsetDateTime.now())
                .build();

        when(salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(issuedInternalInvoice));
        when(integrationLogRepository.findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                invoiceId, "ISSUE_EINVOICE", idempotencyKey, "SUCCESS")).thenReturn(Optional.empty());
        when(salesInvoiceItemRepository.findByInvoiceIdOrderByInvoiceItemIdAsc(invoiceId)).thenReturn(List.of(item));
        when(salesInvoiceService.linkElectronicInvoice(eq(invoiceId), any(LinkElectronicInvoiceRequest.class)))
                .thenReturn(linkedResponse);

        SalesInvoiceResponse firstResult = complianceService.issueElectronicInvoice(invoiceId, request);
        assertThat(firstResult.getProviderCode()).isEqualTo("MISA_MEINVOICE");
        assertThat(firstResult.getInvoiceSymbol()).isEqualTo("1C26TAA");

        ArgumentCaptor<EInvoiceIntegrationLog> logCaptor = ArgumentCaptor.forClass(EInvoiceIntegrationLog.class);
        verify(integrationLogRepository).saveAndFlush(logCaptor.capture());
        EInvoiceIntegrationLog savedLog = logCaptor.getValue();
        assertThat(savedLog.getActionName()).isEqualTo("ISSUE_EINVOICE");
        assertThat(savedLog.getStatus()).isEqualTo("SUCCESS");
        assertThat(savedLog.getIdempotencyKey()).isEqualTo(idempotencyKey);
        assertThat(savedLog.getProviderCode()).isEqualTo("MISA_MEINVOICE");

        // Replay with same idempotencyKey
        when(integrationLogRepository.findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                invoiceId, "ISSUE_EINVOICE", idempotencyKey, "SUCCESS")).thenReturn(Optional.of(savedLog));
        when(salesInvoiceService.getInvoiceDetail(invoiceId)).thenReturn(linkedResponse);

        SalesInvoiceResponse replayResult = complianceService.issueElectronicInvoice(invoiceId, request);
        assertThat(replayResult).isEqualTo(linkedResponse);

        // Call with different idempotencyKey after already signed -> throws EINVOICE_ALREADY_ISSUED
        issuedInternalInvoice.setProviderInvoiceId(linkedResponse.getProviderInvoiceId());
        issuedInternalInvoice.setSignedAt(linkedResponse.getSignedAt());
        UUID otherKey = UUID.randomUUID();
        when(integrationLogRepository.findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                invoiceId, "ISSUE_EINVOICE", otherKey, "SUCCESS")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> complianceService.issueElectronicInvoice(
                invoiceId, new IssueElectronicInvoiceRequest(otherKey, "MISA_MEINVOICE", "1C26TAA", false)))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(EInvoiceErrorCode.EINVOICE_ALREADY_ISSUED));
    }

    @Test
    @DisplayName("4b. issueElectronicInvoice with useExternalApi=true without env config throws PROVIDER_NOT_CONFIGURED (EINV_008)")
    void issueElectronicInvoice_externalWithoutEnvConfigThrowsProviderNotConfigured() {
        SalesInvoice issuedInternalInvoice = SalesInvoice.builder()
                .invoiceId(invoiceId)
                .invoiceCode("INV-SO-2026-0001-B01")
                .orderId(orderId)
                .customerId(customerId)
                .invoiceType("STORE")
                .status(SalesInvoiceStatus.ISSUED.name())
                .createdBy(actorId)
                .issueDate(OffsetDateTime.now())
                .build();
        SalesInvoiceItem item = SalesInvoiceItem.builder()
                .invoiceItemId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .orderItemId(UUID.randomUUID())
                .variantId(UUID.randomUUID())
                .description("Lavabo")
                .quantity(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000"))
                .lineTotal(new BigDecimal("1000000"))
                .build();

        when(salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(issuedInternalInvoice));
        when(salesInvoiceItemRepository.findByInvoiceIdOrderByInvoiceItemIdAsc(invoiceId)).thenReturn(List.of(item));

        IssueElectronicInvoiceRequest liveRequest = new IssueElectronicInvoiceRequest(
                UUID.randomUUID(), "MISA_MEINVOICE", "1C26TAA", true);

        assertThatThrownBy(() -> complianceService.issueElectronicInvoice(invoiceId, liveRequest))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getErrorCode()).isEqualTo(EInvoiceErrorCode.PROVIDER_NOT_CONFIGURED);
                    assertThat(appEx.getMessage()).contains("AQUASUITE_EINVOICE_BASE_URL");
                });
    }

    @Test
    @DisplayName("5. sendElectronicInvoiceEmail uses customer email fallback and logs SEND_EMAIL")
    void sendElectronicInvoiceEmail_resolvesCustomerEmailAndLogs() {
        SalesInvoice signedInvoice = buildSignedInvoice(OffsetDateTime.now());
        Customer customer = Customer.builder()
                .customerId(customerId)
                .customerName("Nguyễn Văn An")
                .email("an.nguyen@example.com")
                .phone("0909998887")
                .build();

        when(salesInvoiceRepository.findById(invoiceId)).thenReturn(Optional.of(signedInvoice));
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));

        EInvoiceIntegrationLogResponse logRes = complianceService.sendElectronicInvoiceEmail(
                invoiceId, new SendElectronicInvoiceEmailRequest(null, "Kính gửi anh An bản thể hiện HĐĐT."));

        assertThat(logRes.actionName()).isEqualTo("SEND_EMAIL");
        assertThat(logRes.status()).isEqualTo("SUCCESS");

        ArgumentCaptor<EInvoiceEmailNotificationPort.EInvoiceEmailPayload> payloadCaptor =
                ArgumentCaptor.forClass(EInvoiceEmailNotificationPort.EInvoiceEmailPayload.class);
        verify(emailNotificationPort).sendEInvoiceNotification(payloadCaptor.capture());
        assertThat(payloadCaptor.getValue().recipientEmail()).isEqualTo("an.nguyen@example.com");
        assertThat(payloadCaptor.getValue().providerInvoiceId()).isEqualTo("00001234");
    }

    @Test
    @DisplayName("6. getComplianceHistory exposes signed lock flags, notices and integration logs")
    void getComplianceHistory_returnsSignedLockFlagsAndChain() {
        SalesInvoice signedInvoice = buildSignedInvoice(OffsetDateTime.now());
        Order order = Order.builder().orderId(orderId).orderCode("SO-20261205-0001").build();
        EInvoiceErrorNotice notice = EInvoiceErrorNotice.builder()
                .noticeId(UUID.randomUUID())
                .noticeCode("TB04-202612-ABCDEF")
                .originalInvoiceId(invoiceId)
                .actionType(EInvoiceActionType.NOTICE_04_SS)
                .errorCategory(EInvoiceErrorCategory.BUYER_NAME_ADDRESS)
                .legalReferenceText("Thông báo 04/SS-HĐĐT")
                .errorReason("Sai địa chỉ")
                .taxAuthorityStatus(TaxAuthorityNoticeStatus.ACCEPTED)
                .createdBy(actorId)
                .createdAt(OffsetDateTime.now())
                .build();
        EInvoiceIntegrationLog logEntry = EInvoiceIntegrationLog.builder()
                .logId(UUID.randomUUID())
                .invoiceId(invoiceId)
                .providerCode("MISA_MEINVOICE")
                .actionName("ISSUE_EINVOICE")
                .requestSummary(Map.of("invoiceCode", signedInvoice.getInvoiceCode()))
                .responseSummary(Map.of("providerInvoiceId", "00001234"))
                .status("SUCCESS")
                .actorId(actorId)
                .createdAt(OffsetDateTime.now())
                .build();

        when(salesInvoiceRepository.findById(invoiceId)).thenReturn(Optional.of(signedInvoice));
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(errorNoticeRepository.findByOriginalInvoiceIdOrderByCreatedAtDesc(invoiceId)).thenReturn(List.of(notice));
        when(errorNoticeRepository.findByResultingInvoiceIdOrderByCreatedAtDesc(invoiceId)).thenReturn(List.of());
        when(salesInvoiceRepository.findByOrderIdOrderByBatchNoAscCreatedAtAsc(orderId)).thenReturn(List.of(signedInvoice));
        when(integrationLogRepository.findByInvoiceIdOrderByCreatedAtDesc(invoiceId)).thenReturn(List.of(logEntry));

        EInvoiceComplianceHistoryResponse history = complianceService.getComplianceHistory(invoiceId);

        assertThat(history.signedEInvoiceLockedFromCancel()).isTrue();
        assertThat(history.canCancelDraft()).isFalse();
        assertThat(history.orderCode()).isEqualTo("SO-20261205-0001");
        assertThat(history.notices()).hasSize(1);
        assertThat(history.logs()).hasSize(1);
    }

    @Test
    void issueElectronicInvoiceRejectsPendingItemChangeBeforeProviderCall() {
        SalesInvoice invoice = SalesInvoice.builder().invoiceId(invoiceId).invoiceCode("INV-TEST")
                .orderId(orderId).customerId(customerId).invoiceType("STORE").status("ISSUED")
                .createdBy(actorId).build();
        when(salesInvoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(orderModificationRequestRepository.existsByOrderIdAndRequestStatusInAndRequestTypeIn(
                eq(orderId), any(), any())).thenReturn(true);
        assertThatThrownBy(() -> complianceService.issueElectronicInvoice(invoiceId,
                new IssueElectronicInvoiceRequest(null, "MANUAL", null, false)))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(com.aquasuite.ims.exception.sales.SalesErrorCode.INVOICE_MODIFICATION_BLOCKED_BY_UC26));
        verify(salesInvoiceService, never()).linkElectronicInvoice(any(), any());
        verify(salesInvoiceItemRepository, never()).findByInvoiceIdOrderByInvoiceItemIdAsc(invoiceId);
    }

    private SalesInvoice buildSignedInvoice(OffsetDateTime signedAt) {
        return SalesInvoice.builder()
                .invoiceId(invoiceId)
                .invoiceCode("INV-SO-2026-0001-B01")
                .orderId(orderId)
                .customerId(customerId)
                .invoiceType("STORE")
                .batchNo(1)
                .batchName("Đợt 1")
                .status(SalesInvoiceStatus.ISSUED.name())
                .providerCode("MISA_MEINVOICE")
                .providerInvoiceId("00001234")
                .invoiceSymbol("1C26TAA")
                .issueDate(signedAt)
                .signedAt(signedAt)
                .subtotal(new BigDecimal("10000000"))
                .discountAmount(BigDecimal.ZERO)
                .taxAmount(new BigDecimal("1000000"))
                .totalAmount(new BigDecimal("11000000"))
                .createdBy(actorId)
                .createdAt(signedAt)
                .build();
    }
}
