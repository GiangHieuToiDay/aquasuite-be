package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.controller.finance.AccountingDashboardController;
import com.aquasuite.ims.controller.finance.AccountsPayableController;
import com.aquasuite.ims.controller.finance.CustomerDebtController;
import com.aquasuite.ims.controller.finance.FinancialReportController;
import com.aquasuite.ims.controller.finance.PaymentVoucherController;
import com.aquasuite.ims.controller.sales.SalesInvoiceController;
import com.aquasuite.ims.dto.finance.command.PendingCustomerRefundCommand;
import com.aquasuite.ims.dto.finance.request.ConfirmVoucherPaidRequest;
import com.aquasuite.ims.dto.finance.request.CreatePaymentAllocationRequest;
import com.aquasuite.ims.dto.finance.request.CreatePaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.CreateSupplierInvoiceRequest;
import com.aquasuite.ims.dto.finance.request.PaymentAllocationLineRequest;
import com.aquasuite.ims.dto.finance.request.ProposeSupplierPaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.ProposedInvoicePaymentLineRequest;
import com.aquasuite.ims.dto.finance.request.SupplierInvoiceItemRequest;
import com.aquasuite.ims.dto.finance.request.VoucherActionReasonRequest;
import com.aquasuite.ims.dto.finance.request.VoucherSupplierAllocationItemRequest;
import com.aquasuite.ims.dto.finance.response.AccountingDashboardOverviewResponse;
import com.aquasuite.ims.dto.finance.response.PaymentAllocationTargetsResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherDetailResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherListItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlDrilldownItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.ProposedPaymentVoucherResponse;
import com.aquasuite.ims.dto.finance.response.RefundCandidateResponse;
import com.aquasuite.ims.dto.finance.response.RefundSettlementView;
import com.aquasuite.ims.dto.finance.response.SupplierInvoiceDetailResponse;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.sales.request.IssueElectronicInvoiceRequest;
import com.aquasuite.ims.dto.sales.response.EInvoiceComplianceHistoryResponse;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceDebtDto;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceResponse;
import com.aquasuite.ims.dto.sales.response.SalesOrderPaymentInfoDto;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.entity.finance.PaymentInvoiceAllocation;
import com.aquasuite.ims.entity.finance.PaymentReceiptRefundSettlement;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierFinanceProfile;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.SupplierInvoiceGrnLink;
import com.aquasuite.ims.entity.finance.SupplierInvoiceItem;
import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.entity.inventory.GoodsReceipt;
import com.aquasuite.ims.entity.inventory.GoodsReceiptItem;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.entity.sales.EInvoiceErrorNotice;
import com.aquasuite.ims.entity.sales.EInvoiceIntegrationLog;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.enums.crm.CustomerType;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.aquasuite.ims.enums.finance.LineMatchStatus;
import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentAllocationStatus;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.sales.SalesInvoiceStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.finance.AccountsPayableErrorCode;
import com.aquasuite.ims.exception.finance.PaymentAllocationErrorCode;
import com.aquasuite.ims.exception.finance.PaymentVoucherErrorCode;
import com.aquasuite.ims.exception.sales.EInvoiceErrorCode;
import com.aquasuite.ims.integration.sales.ConfigurableElectronicInvoiceAdapter;
import com.aquasuite.ims.integration.sales.EInvoiceEmailNotificationPort;
import com.aquasuite.ims.integration.sales.ManualElectronicInvoiceAdapter;
import com.aquasuite.ims.mapper.finance.PaymentAllocationMapper;
import com.aquasuite.ims.repository.catalog.BrandRepository;
import com.aquasuite.ims.repository.catalog.CategoryRepository;
import com.aquasuite.ims.repository.catalog.ProductRepository;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.repository.finance.CashAccountRepository;
import com.aquasuite.ims.repository.finance.PaymentInvoiceAllocationRepository;
import com.aquasuite.ims.repository.finance.PaymentReceiptRefundSettlementRepository;
import com.aquasuite.ims.repository.finance.PaymentVoucherRepository;
import com.aquasuite.ims.repository.finance.SupplierFinanceProfileRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceGrnLinkRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceItemRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceRepository;
import com.aquasuite.ims.repository.finance.SupplierPaymentAllocationRepository;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import com.aquasuite.ims.repository.iam.UserRepository;
import com.aquasuite.ims.repository.inventory.GoodsReceiptItemRepository;
import com.aquasuite.ims.repository.inventory.GoodsReceiptRepository;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.repository.sales.EInvoiceErrorNoticeRepository;
import com.aquasuite.ims.repository.sales.EInvoiceIntegrationLogRepository;
import com.aquasuite.ims.repository.sales.OrderItemRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceItemRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.crm.CustomerService;
import com.aquasuite.ims.service.finance.CreditControlService;
import com.aquasuite.ims.service.finance.PaymentService;
import com.aquasuite.ims.service.finance.SupplierReconciliationPdfService;
import com.aquasuite.ims.service.finance.impl.AccountingDashboardServiceImpl;
import com.aquasuite.ims.service.finance.impl.AccountsPayableServiceImpl;
import com.aquasuite.ims.service.finance.impl.FinancialReportServiceImpl;
import com.aquasuite.ims.service.finance.impl.PaymentAllocationServiceImpl;
import com.aquasuite.ims.service.finance.impl.PaymentSettlementServiceImpl;
import com.aquasuite.ims.service.finance.impl.PaymentVoucherServiceImpl;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.service.sales.impl.ElectronicInvoiceComplianceServiceImpl;
import com.aquasuite.ims.service.sales.impl.SalesInvoiceServiceImpl;
import com.aquasuite.ims.util.VietnameseMoneyTextUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.client.RestClient;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

/**
 * Independent QA, RBAC & Cross-Module Workflow Audit across UC-11.8/11.9, UC-25.1, UC-26, UC-27, UC-27.1, UC-28, and UC-24.
 * Wires real service implementations together over shared in-memory repository state.
 */
@ExtendWith(MockitoExtension.class)
class AccountingErpCrossModuleQaTest {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final ZoneOffset VN_OFFSET = ZoneOffset.ofHours(7);

    // ── Shared Repository & External Port Mocks (backed by in-memory stores) ──
    @Mock private CashAccountRepository cashAccountRepository;
    @Mock private PaymentVoucherRepository paymentVoucherRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private PaymentReceiptRefundSettlementRepository paymentReceiptRefundSettlementRepository;
    @Mock private PaymentInvoiceAllocationRepository paymentInvoiceAllocationRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private SupplierFinanceProfileRepository supplierFinanceProfileRepository;
    @Mock private SupplierInvoiceRepository supplierInvoiceRepository;
    @Mock private SupplierInvoiceItemRepository supplierInvoiceItemRepository;
    @Mock private SupplierInvoiceGrnLinkRepository supplierInvoiceGrnLinkRepository;
    @Mock private SupplierPaymentAllocationRepository supplierPaymentAllocationRepository;
    @Mock private PurchaseOrderRepository purchaseOrderRepository;
    @Mock private PurchaseOrderItemRepository purchaseOrderItemRepository;
    @Mock private GoodsReceiptRepository goodsReceiptRepository;
    @Mock private GoodsReceiptItemRepository goodsReceiptItemRepository;
    @Mock private ProductVariantRepository productVariantRepository;
    @Mock private ProductRepository productRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private BrandRepository brandRepository;
    @Mock private InventoryRepository inventoryRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private SalesInvoiceRepository salesInvoiceRepository;
    @Mock private SalesInvoiceItemRepository salesInvoiceItemRepository;
    @Mock private OrderModificationRequestRepository orderModificationRequestRepository;
    @Mock private EInvoiceErrorNoticeRepository eInvoiceErrorNoticeRepository;
    @Mock private EInvoiceIntegrationLogRepository eInvoiceIntegrationLogRepository;
    @Mock private UserRepository userRepository;

    @Mock private IamQueryService iamQueryService;
    @Mock private SalesQueryService salesQueryService;
    @Mock private PaymentAllocationMapper paymentAllocationMapper;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private CatalogLookupService catalogLookupService;
    @Mock private InventoryService inventoryService;
    @Mock private PaymentService paymentService;
    @Mock private CreditControlService creditControlService;
    @Mock private CustomerService customerService;
    @Mock private EInvoiceEmailNotificationPort emailNotificationPort;

    // ── In-memory Stores ──
    private Map<UUID, CashAccount> cashAccountStore;
    private Map<UUID, PaymentVoucher> voucherStore;
    private Map<UUID, Transaction> transactionStore;
    private Map<UUID, PaymentReceiptRefundSettlement> settlementStore;
    private Map<UUID, PaymentInvoiceAllocation> paymentInvoiceAllocationStore;
    private Map<UUID, Supplier> supplierStore;
    private Map<UUID, SupplierFinanceProfile> supplierProfileStore;
    private Map<UUID, SupplierInvoice> supplierInvoiceStore;
    private Map<UUID, SupplierInvoiceItem> supplierInvoiceItemStore;
    private Map<UUID, SupplierInvoiceGrnLink> supplierInvoiceGrnLinkStore;
    private Map<UUID, SupplierPaymentAllocation> supplierAllocationStore;
    private Map<UUID, PurchaseOrder> poStore;
    private Map<UUID, PurchaseOrderItem> poItemStore;
    private Map<UUID, GoodsReceipt> grnStore;
    private Map<UUID, GoodsReceiptItem> grnItemStore;
    private Map<UUID, ProductVariant> variantStore;
    private Map<UUID, Customer> customerStore;
    private Map<UUID, Order> orderStore;
    private Map<UUID, OrderItem> orderItemStore;
    private Map<UUID, SalesInvoice> salesInvoiceStore;
    private Map<UUID, SalesInvoiceItem> salesInvoiceItemStore;
    private Map<UUID, EInvoiceErrorNotice> errorNoticeStore;
    private Map<UUID, EInvoiceIntegrationLog> integrationLogStore;
    private Map<UUID, UserSummaryDto> userStore;

    private AtomicReference<UUID> currentActorId;

    // ── Real Wired Services ──
    private PaymentSettlementServiceImpl paymentSettlementService;
    private PaymentVoucherServiceImpl paymentVoucherService;
    private PaymentAllocationServiceImpl paymentAllocationService;
    private AccountsPayableServiceImpl accountsPayableService;
    private FinancialReportServiceImpl financialReportService;
    private AccountingDashboardServiceImpl accountingDashboardService;
    private SalesInvoiceServiceImpl salesInvoiceService;
    private ElectronicInvoiceComplianceServiceImpl eInvoiceComplianceService;

    // ── Actors & Common Fixtures ──
    private UUID accountant1Id;
    private UUID accountant2Id;
    private UUID shopOwnerId;
    private UUID salesStaffId;
    private UUID cashAccountId;
    private UUID bankAccountId;
    private UUID supplierId;
    private UUID customerId;

    @BeforeEach
    void setUp() {
        cashAccountStore = new LinkedHashMap<>();
        voucherStore = new LinkedHashMap<>();
        transactionStore = new LinkedHashMap<>();
        settlementStore = new LinkedHashMap<>();
        paymentInvoiceAllocationStore = new LinkedHashMap<>();
        supplierStore = new LinkedHashMap<>();
        supplierProfileStore = new LinkedHashMap<>();
        supplierInvoiceStore = new LinkedHashMap<>();
        supplierInvoiceItemStore = new LinkedHashMap<>();
        supplierInvoiceGrnLinkStore = new LinkedHashMap<>();
        supplierAllocationStore = new LinkedHashMap<>();
        poStore = new LinkedHashMap<>();
        poItemStore = new LinkedHashMap<>();
        grnStore = new LinkedHashMap<>();
        grnItemStore = new LinkedHashMap<>();
        variantStore = new LinkedHashMap<>();
        customerStore = new LinkedHashMap<>();
        orderStore = new LinkedHashMap<>();
        orderItemStore = new LinkedHashMap<>();
        salesInvoiceStore = new LinkedHashMap<>();
        salesInvoiceItemStore = new LinkedHashMap<>();
        errorNoticeStore = new LinkedHashMap<>();
        integrationLogStore = new LinkedHashMap<>();
        userStore = new LinkedHashMap<>();

        accountant1Id = UUID.randomUUID();
        accountant2Id = UUID.randomUUID();
        shopOwnerId = UUID.randomUUID();
        salesStaffId = UUID.randomUUID();
        currentActorId = new AtomicReference<>(accountant1Id);

        userStore.put(accountant1Id, UserSummaryDto.builder()
                .id(accountant1Id).username("ketoan1").fullName("Nguyễn Kế Toán 1").roles(List.of("ACCOUNTANT")).build());
        userStore.put(accountant2Id, UserSummaryDto.builder()
                .id(accountant2Id).username("ketoan2").fullName("Trần Kế Toán 2").roles(List.of("ACCOUNTANT")).build());
        userStore.put(shopOwnerId, UserSummaryDto.builder()
                .id(shopOwnerId).username("owner").fullName("Chủ Cửa Hàng").roles(List.of("SHOP_OWNER")).build());
        userStore.put(salesStaffId, UserSummaryDto.builder()
                .id(salesStaffId).username("sales1").fullName("Lê Bán Hàng").roles(List.of("SALES_STAFF")).build());

        cashAccountId = UUID.randomUUID();
        bankAccountId = UUID.randomUUID();
        cashAccountStore.put(cashAccountId, CashAccount.builder()
                .cashAccountId(cashAccountId)
                .accountCode("CASH_MAIN")
                .accountName("Quỹ tiền mặt chính")
                .accountType(CashAccountType.CASH)
                .openingBalance(new BigDecimal("100000000.00"))
                .currentBalance(new BigDecimal("100000000.00"))
                .minAlertBalance(new BigDecimal("5000000.00"))
                .isDefault(true)
                .status(CashAccountStatus.ACTIVE)
                .createdAt(OffsetDateTime.now())
                .updatedAt(OffsetDateTime.now())
                .build());
        cashAccountStore.put(bankAccountId, CashAccount.builder()
                .cashAccountId(bankAccountId)
                .accountCode("BANK_MAIN")
                .accountName("Vietcombank")
                .accountType(CashAccountType.BANK)
                .bankName("Vietcombank")
                .bankAccountNo("0011009998888")
                .accountHolder("CONG TY TNHH AQUASUITE VIET NAM")
                .openingBalance(new BigDecimal("50000000.00"))
                .currentBalance(new BigDecimal("50000000.00"))
                .minAlertBalance(new BigDecimal("10000000.00"))
                .isDefault(true)
                .status(CashAccountStatus.ACTIVE)
                .createdAt(OffsetDateTime.now())
                .updatedAt(OffsetDateTime.now())
                .build());

        supplierId = UUID.randomUUID();
        supplierStore.put(supplierId, Supplier.builder()
                .supplierId(supplierId)
                .supplierCode("NCC-TOTO")
                .supplierName("Công ty TNHH TOTO Việt Nam")
                .taxCode("0101234567")
                .phone("02439998888")
                .email("ap@toto.vn")
                .address("KCN Thăng Long, Hà Nội")
                .status(SupplierStatus.ACTIVE)
                .build());
        supplierProfileStore.put(supplierId, SupplierFinanceProfile.builder()
                .supplierId(supplierId)
                .bankName("Vietcombank")
                .bankBranch("Hà Nội")
                .bankAccountNo("001100555666")
                .bankAccountHolder("CONG TY TOTO VIET NAM")
                .defaultPaymentTermDays(30)
                .creditLimit(new BigDecimal("500000000.00"))
                .build());

        customerId = UUID.randomUUID();
        customerStore.put(customerId, Customer.builder()
                .customerId(customerId)
                .customerCode("KH-B2B-001")
                .customerName("Công ty Xây dựng Bách Khoa")
                .phone("0901234567")
                .email("ketoan@bachkhoa.vn")
                .customerType(CustomerType.CONTRACTOR)
                .taxCode("0109876543")
                .build());

        stubInMemoryRepositories();

        // Wire real services together
        paymentSettlementService = new PaymentSettlementServiceImpl(
                transactionRepository,
                paymentReceiptRefundSettlementRepository);

        paymentVoucherService = new PaymentVoucherServiceImpl(
                cashAccountRepository,
                paymentVoucherRepository,
                supplierInvoiceRepository,
                supplierPaymentAllocationRepository,
                transactionRepository,
                paymentSettlementService,
                iamQueryService,
                supplierRepository,
                customerRepository,
                orderRepository);

        paymentAllocationService = new PaymentAllocationServiceImpl(
                transactionRepository,
                paymentInvoiceAllocationRepository,
                paymentReceiptRefundSettlementRepository,
                salesQueryService,
                salesQueryService,
                paymentAllocationMapper,
                eventPublisher);

        accountsPayableService = new AccountsPayableServiceImpl(
                supplierRepository,
                supplierFinanceProfileRepository,
                supplierInvoiceRepository,
                supplierInvoiceGrnLinkRepository,
                supplierInvoiceItemRepository,
                purchaseOrderRepository,
                purchaseOrderItemRepository,
                goodsReceiptRepository,
                goodsReceiptItemRepository,
                productVariantRepository,
                cashAccountRepository,
                paymentVoucherRepository,
                supplierPaymentAllocationRepository,
                new SupplierReconciliationPdfService());

        financialReportService = new FinancialReportServiceImpl(
                orderRepository,
                orderItemRepository,
                salesInvoiceRepository,
                productRepository,
                productVariantRepository,
                categoryRepository,
                brandRepository,
                inventoryRepository,
                customerRepository,
                supplierRepository,
                paymentVoucherRepository,
                supplierInvoiceRepository,
                supplierPaymentAllocationRepository,
                transactionRepository,
                paymentInvoiceAllocationRepository,
                paymentReceiptRefundSettlementRepository,
                userRepository);

        accountingDashboardService = new AccountingDashboardServiceImpl(
                cashAccountRepository,
                paymentVoucherRepository,
                supplierInvoiceRepository,
                transactionRepository,
                paymentInvoiceAllocationRepository,
                paymentReceiptRefundSettlementRepository,
                salesInvoiceRepository,
                eInvoiceIntegrationLogRepository,
                customerRepository,
                supplierRepository,
                orderRepository,
                financialReportService);

        salesInvoiceService = new SalesInvoiceServiceImpl(
                salesInvoiceRepository,
                salesInvoiceItemRepository,
                orderRepository,
                orderItemRepository,
                orderModificationRequestRepository,
                catalogLookupService,
                inventoryService,
                paymentService,
                creditControlService,
                customerService,
                iamQueryService,
                eventPublisher,
                null);

        eInvoiceComplianceService = new ElectronicInvoiceComplianceServiceImpl(
                salesInvoiceRepository,
                salesInvoiceItemRepository,
                eInvoiceErrorNoticeRepository,
                eInvoiceIntegrationLogRepository,
                orderRepository,
                orderModificationRequestRepository,
                customerRepository,
                iamQueryService,
                salesInvoiceService,
                new ManualElectronicInvoiceAdapter(),
                new ConfigurableElectronicInvoiceAdapter(RestClient.builder(), "MISA_MEINVOICE", "", ""),
                emailNotificationPort,
                "MANUAL");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void actAs(UUID userId, String role) {
        currentActorId.set(userId);
        var auth = new UsernamePasswordAuthenticationToken(
                userId.toString(),
                "token",
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @SuppressWarnings("unchecked")
    private void stubInMemoryRepositories() {
        // IAM
        lenient().when(iamQueryService.getCurrentUserId()).thenAnswer(inv -> currentActorId.get());
        lenient().when(iamQueryService.getUserById(any(UUID.class))).thenAnswer(inv -> userStore.get(inv.getArgument(0)));

        // CashAccount
        lenient().when(cashAccountRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(cashAccountStore.get(inv.getArgument(0))));
        lenient().when(cashAccountRepository.findByIdForUpdate(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(cashAccountStore.get(inv.getArgument(0))));
        lenient().when(cashAccountRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(cashAccountStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(cashAccountRepository.save(any(CashAccount.class)))
                .thenAnswer(inv -> {
                    CashAccount acc = inv.getArgument(0);
                    if (acc.getCreatedAt() == null) acc.prePersist();
                    else acc.preUpdate();
                    cashAccountStore.put(acc.getCashAccountId(), acc);
                    return acc;
                });
        lenient().when(cashAccountRepository.findByStatusOrderByAccountTypeAscIsDefaultDescAccountCodeAsc(any()))
                .thenAnswer(inv -> {
                    CashAccountStatus st = inv.getArgument(0);
                    return cashAccountStore.values().stream()
                            .filter(a -> a.getStatus() == st)
                            .sorted(Comparator.comparing(CashAccount::getAccountType)
                                    .thenComparing(CashAccount::getIsDefault, Comparator.reverseOrder())
                                    .thenComparing(CashAccount::getAccountCode))
                            .toList();
                });
        lenient().when(cashAccountRepository.findFirstByAccountTypeAndIsDefaultTrueAndStatus(any(), any()))
                .thenAnswer(inv -> {
                    CashAccountType t = inv.getArgument(0);
                    CashAccountStatus s = inv.getArgument(1);
                    return cashAccountStore.values().stream()
                            .filter(a -> a.getAccountType() == t && Boolean.TRUE.equals(a.getIsDefault()) && a.getStatus() == s)
                            .findFirst();
                });

        // PaymentVoucher
        lenient().when(paymentVoucherRepository.save(any(PaymentVoucher.class)))
                .thenAnswer(inv -> saveVoucher(inv.getArgument(0)));
        lenient().when(paymentVoucherRepository.saveAndFlush(any(PaymentVoucher.class)))
                .thenAnswer(inv -> saveVoucher(inv.getArgument(0)));
        lenient().when(paymentVoucherRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(voucherStore.get(inv.getArgument(0))));
        lenient().when(paymentVoucherRepository.findByIdForUpdate(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(voucherStore.get(inv.getArgument(0))));
        lenient().when(paymentVoucherRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(voucherStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(paymentVoucherRepository.findByIdempotencyKey(any()))
                .thenAnswer(inv -> {
                    UUID key = inv.getArgument(0);
                    if (key == null) return Optional.empty();
                    return voucherStore.values().stream()
                            .filter(v -> key.equals(v.getIdempotencyKey()))
                            .findFirst();
                });
        lenient().when(paymentVoucherRepository.existsByVoucherCode(anyString()))
                .thenAnswer(inv -> {
                    String code = inv.getArgument(0);
                    return voucherStore.values().stream().anyMatch(v -> Objects.equals(code, v.getVoucherCode()));
                });
        lenient().when(paymentVoucherRepository.count()).thenAnswer(inv -> (long) voucherStore.size());
        lenient().when(paymentVoucherRepository.findFirstByLinkedRefundTransactionIdAndStatusNotIn(any(), anyCollection()))
                .thenAnswer(inv -> {
                    UUID refundTxId = inv.getArgument(0);
                    Collection<PaymentVoucherStatus> excluded = inv.getArgument(1);
                    return voucherStore.values().stream()
                            .filter(v -> Objects.equals(refundTxId, v.getLinkedRefundTransactionId()))
                            .filter(v -> !excluded.contains(v.getStatus()))
                            .findFirst();
                });
        lenient().when(paymentVoucherRepository.findByLinkedRefundTransactionIdIn(anyCollection()))
                .thenAnswer(inv -> {
                    Collection<UUID> ids = inv.getArgument(0);
                    return voucherStore.values().stream()
                            .filter(v -> v.getLinkedRefundTransactionId() != null && ids.contains(v.getLinkedRefundTransactionId()))
                            .toList();
                });
        lenient().when(paymentVoucherRepository.findByStatusAndIsPnlCountedTrueAndVoucherDateBetweenOrderByVoucherDateDesc(
                        any(), any(), any()))
                .thenAnswer(inv -> {
                    PaymentVoucherStatus st = inv.getArgument(0);
                    LocalDate from = inv.getArgument(1);
                    LocalDate to = inv.getArgument(2);
                    return voucherStore.values().stream()
                            .filter(v -> v.getStatus() == st)
                            .filter(v -> Boolean.TRUE.equals(v.getIsPnlCounted()))
                            .filter(v -> v.getVoucherDate() != null
                                    && !v.getVoucherDate().isBefore(from) && !v.getVoucherDate().isAfter(to))
                            .sorted(Comparator.comparing(PaymentVoucher::getVoucherDate).reversed())
                            .toList();
                });
        lenient().when(paymentVoucherRepository.findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
                        any(), any(), any()))
                .thenAnswer(inv -> {
                    PaymentVoucherStatus st = inv.getArgument(0);
                    LocalDate from = inv.getArgument(1);
                    LocalDate to = inv.getArgument(2);
                    return voucherStore.values().stream()
                            .filter(v -> v.getStatus() == st)
                            .filter(v -> v.getVoucherDate() != null
                                    && !v.getVoucherDate().isBefore(from) && !v.getVoucherDate().isAfter(to))
                            .sorted(Comparator.comparing(PaymentVoucher::getVoucherDate))
                            .toList();
                });
        lenient().when(paymentVoucherRepository.findAll(any(Specification.class)))
                .thenAnswer(inv -> new ArrayList<>(voucherStore.values()));

        // Transaction
        lenient().when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(inv -> saveTransaction(inv.getArgument(0)));
        lenient().when(transactionRepository.saveAndFlush(any(Transaction.class)))
                .thenAnswer(inv -> saveTransaction(inv.getArgument(0)));
        lenient().when(transactionRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(transactionStore.get(inv.getArgument(0))));
        lenient().when(transactionRepository.findByIdForUpdate(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(transactionStore.get(inv.getArgument(0))));
        lenient().when(transactionRepository.findOrderIdById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(transactionStore.get(inv.getArgument(0)))
                        .map(Transaction::getOrderId));
        lenient().when(transactionRepository.findByOrderIdAndTransactionTypeIgnoreCase(any(), anyString()))
                .thenAnswer(inv -> {
                    UUID oId = inv.getArgument(0);
                    String type = inv.getArgument(1);
                    return transactionStore.values().stream()
                            .filter(t -> Objects.equals(oId, t.getOrderId()) && type.equalsIgnoreCase(t.getTransactionType()))
                            .toList();
                });
        lenient().when(transactionRepository.findByCustomerIdInAndStatusIgnoreCase(anyCollection(), anyString()))
                .thenAnswer(inv -> {
                    Collection<UUID> cIds = inv.getArgument(0);
                    String st = inv.getArgument(1);
                    return transactionStore.values().stream()
                            .filter(t -> cIds.contains(t.getCustomerId()) && st.equalsIgnoreCase(t.getStatus()))
                            .toList();
                });
        lenient().when(transactionRepository.findAll(any(Specification.class)))
                .thenAnswer(inv -> new ArrayList<>(transactionStore.values()));
        lenient().when(transactionRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenAnswer(inv -> transactionStore.values().stream()
                        .filter(t -> "PENDING".equalsIgnoreCase(t.getStatus()))
                        .sorted(Comparator.comparing(Transaction::getTransactionDate,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                        .toList());

        // PaymentReceiptRefundSettlement
        lenient().when(paymentReceiptRefundSettlementRepository.saveAllAndFlush(any()))
                .thenAnswer(inv -> {
                    List<PaymentReceiptRefundSettlement> list = new ArrayList<>();
                    for (PaymentReceiptRefundSettlement s : (Iterable<PaymentReceiptRefundSettlement>) inv.getArgument(0)) {
                        s.prePersist();
                        settlementStore.put(s.getSettlementId(), s);
                        list.add(s);
                    }
                    return list;
                });
        lenient().when(paymentReceiptRefundSettlementRepository.findAll())
                .thenAnswer(inv -> new ArrayList<>(settlementStore.values()));
        lenient().doAnswer(inv -> {
            for (PaymentReceiptRefundSettlement s : (Iterable<PaymentReceiptRefundSettlement>) inv.getArgument(0)) {
                settlementStore.remove(s.getSettlementId());
            }
            return null;
        }).when(paymentReceiptRefundSettlementRepository).deleteAll(any());
        lenient().when(paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(anyCollection()))
                .thenAnswer(inv -> {
                    Collection<UUID> receiptIds = inv.getArgument(0);
                    return settlementStore.values().stream()
                            .filter(s -> receiptIds.contains(s.getReceiptTransactionId()))
                            .toList();
                });
        lenient().when(paymentReceiptRefundSettlementRepository.sumByReceiptTransactionId(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID rId = inv.getArgument(0);
                    return settlementStore.values().stream()
                            .filter(s -> Objects.equals(rId, s.getReceiptTransactionId()))
                            .map(PaymentReceiptRefundSettlement::getSettledAmount)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                });
        lenient().when(paymentReceiptRefundSettlementRepository.sumByRefundTransactionId(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID refId = inv.getArgument(0);
                    return settlementStore.values().stream()
                            .filter(s -> Objects.equals(refId, s.getRefundTransactionId()))
                            .map(PaymentReceiptRefundSettlement::getSettledAmount)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                });

        // PaymentInvoiceAllocation
        lenient().when(paymentInvoiceAllocationRepository.findByTransactionIdAndAllocationStatus(any(), any()))
                .thenReturn(List.of());
        lenient().when(paymentInvoiceAllocationRepository.findByTransactionIdInAndAllocationStatus(anyCollection(), any()))
                .thenReturn(List.of());
        lenient().when(paymentInvoiceAllocationRepository.findByInvoiceIdInAndAllocationStatus(anyCollection(), any()))
                .thenReturn(List.of());
        lenient().when(paymentInvoiceAllocationRepository.findByTransactionIdAndAllocationRequestId(any(), any()))
                .thenReturn(List.of());

        // Supplier & Finance Profile
        lenient().when(supplierRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(supplierStore.get(inv.getArgument(0))));
        lenient().when(supplierRepository.existsById(any(UUID.class)))
                .thenAnswer(inv -> supplierStore.containsKey(inv.getArgument(0)));
        lenient().when(supplierRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(supplierStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(supplierRepository.findAll())
                .thenAnswer(inv -> new ArrayList<>(supplierStore.values()));
        lenient().when(supplierFinanceProfileRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(supplierProfileStore.get(inv.getArgument(0))));
        lenient().when(supplierFinanceProfileRepository.findAll())
                .thenAnswer(inv -> new ArrayList<>(supplierProfileStore.values()));

        // PO, GRN & Variants
        lenient().when(purchaseOrderRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(poStore.get(inv.getArgument(0))));
        lenient().when(purchaseOrderRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(poStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(purchaseOrderItemRepository.findByPurchaseOrderPurchaseOrderId(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID poId = inv.getArgument(0);
                    return poItemStore.values().stream()
                            .filter(pi -> pi.getPurchaseOrder() != null
                                    && Objects.equals(poId, pi.getPurchaseOrder().getPurchaseOrderId()))
                            .toList();
                });
        lenient().when(goodsReceiptRepository.findByPurchaseOrderId(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID poId = inv.getArgument(0);
                    return grnStore.values().stream()
                            .filter(g -> Objects.equals(poId, g.getPurchaseOrderId()))
                            .toList();
                });
        lenient().when(goodsReceiptRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(grnStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(goodsReceiptItemRepository.findByGoodsReceiptId(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID gId = inv.getArgument(0);
                    return grnItemStore.values().stream()
                            .filter(gi -> Objects.equals(gId, gi.getGoodsReceiptId()))
                            .toList();
                });
        lenient().when(productVariantRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(variantStore, (Iterable<UUID>) inv.getArgument(0)));

        // SupplierInvoice & Items & GRN Links & Allocations
        lenient().when(supplierInvoiceRepository.save(any(SupplierInvoice.class)))
                .thenAnswer(inv -> {
                    SupplierInvoice si = inv.getArgument(0);
                    if (si.getCreatedAt() == null) si.prePersist();
                    else si.preUpdate();
                    supplierInvoiceStore.put(si.getSupplierInvoiceId(), si);
                    return si;
                });
        lenient().when(supplierInvoiceRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(supplierInvoiceStore.get(inv.getArgument(0))));
        lenient().when(supplierInvoiceRepository.findByIdForUpdate(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(supplierInvoiceStore.get(inv.getArgument(0))));
        lenient().when(supplierInvoiceRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(supplierInvoiceStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(supplierInvoiceRepository.existsActiveDuplicate(any(), anyString(), any()))
                .thenAnswer(inv -> {
                    UUID supId = inv.getArgument(0);
                    String no = inv.getArgument(1);
                    String sym = inv.getArgument(2);
                    String normSym = sym == null ? "" : sym;
                    return supplierInvoiceStore.values().stream()
                            .anyMatch(s -> Objects.equals(supId, s.getSupplierId())
                                    && no.equalsIgnoreCase(s.getSupplierInvoiceNo())
                                    && normSym.equalsIgnoreCase(s.getInvoiceSymbol() == null ? "" : s.getInvoiceSymbol())
                                    && s.getStatus() != SupplierInvoiceStatus.VOIDED);
                });
        lenient().when(supplierInvoiceRepository.findByPurchaseOrderIdAndStatus(any(), any()))
                .thenAnswer(inv -> {
                    UUID poId = inv.getArgument(0);
                    SupplierInvoiceStatus st = inv.getArgument(1);
                    return supplierInvoiceStore.values().stream()
                            .filter(s -> Objects.equals(poId, s.getPurchaseOrderId()) && s.getStatus() == st)
                            .toList();
                });
        lenient().when(supplierInvoiceRepository.findByStatus(any()))
                .thenAnswer(inv -> {
                    SupplierInvoiceStatus st = inv.getArgument(0);
                    return supplierInvoiceStore.values().stream().filter(s -> s.getStatus() == st).toList();
                });
        lenient().when(supplierInvoiceRepository.findByStatusAndPaymentStatusNotOrderByDueDateAscInvoiceDateAsc(any(), any()))
                .thenAnswer(inv -> {
                    SupplierInvoiceStatus st = inv.getArgument(0);
                    SupplierInvoicePaymentStatus excludedPay = inv.getArgument(1);
                    return supplierInvoiceStore.values().stream()
                            .filter(s -> s.getStatus() == st && s.getPaymentStatus() != excludedPay)
                            .sorted(Comparator.comparing(SupplierInvoice::getDueDate)
                                    .thenComparing(SupplierInvoice::getInvoiceDate))
                            .toList();
                });
        lenient().when(supplierInvoiceRepository.findUnpaidBySupplierForFifo(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID supId = inv.getArgument(0);
                    return supplierInvoiceStore.values().stream()
                            .filter(s -> Objects.equals(supId, s.getSupplierId()))
                            .filter(s -> s.getStatus() == SupplierInvoiceStatus.CONFIRMED)
                            .filter(s -> s.getPaymentStatus() != SupplierInvoicePaymentStatus.PAID)
                            .sorted(Comparator.comparing(SupplierInvoice::getDueDate)
                                    .thenComparing(SupplierInvoice::getInvoiceDate))
                            .toList();
                });
        lenient().when(supplierInvoiceRepository.findAll(any(Specification.class)))
                .thenAnswer(inv -> new ArrayList<>(supplierInvoiceStore.values()));

        lenient().when(supplierInvoiceItemRepository.saveAll(any()))
                .thenAnswer(inv -> {
                    List<SupplierInvoiceItem> list = new ArrayList<>();
                    for (SupplierInvoiceItem item : (Iterable<SupplierInvoiceItem>) inv.getArgument(0)) {
                        item.prePersist();
                        supplierInvoiceItemStore.put(item.getSupplierInvoiceItemId(), item);
                        list.add(item);
                    }
                    return list;
                });
        lenient().when(supplierInvoiceItemRepository.findBySupplierInvoiceId(any()))
                .thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    return supplierInvoiceItemStore.values().stream()
                            .filter(i -> Objects.equals(id, i.getSupplierInvoiceId()))
                            .toList();
                });
        lenient().when(supplierInvoiceItemRepository.findBySupplierInvoiceIdIn(anyCollection()))
                .thenAnswer(inv -> {
                    Collection<UUID> ids = inv.getArgument(0);
                    return supplierInvoiceItemStore.values().stream()
                            .filter(i -> ids.contains(i.getSupplierInvoiceId()))
                            .toList();
                });

        lenient().when(supplierInvoiceGrnLinkRepository.saveAll(any()))
                .thenAnswer(inv -> {
                    List<SupplierInvoiceGrnLink> list = new ArrayList<>();
                    for (SupplierInvoiceGrnLink link : (Iterable<SupplierInvoiceGrnLink>) inv.getArgument(0)) {
                        link.prePersist();
                        supplierInvoiceGrnLinkStore.put(link.getLinkId(), link);
                        list.add(link);
                    }
                    return list;
                });
        lenient().when(supplierInvoiceGrnLinkRepository.findBySupplierInvoiceId(any()))
                .thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    return supplierInvoiceGrnLinkStore.values().stream()
                            .filter(l -> Objects.equals(id, l.getSupplierInvoiceId()))
                            .toList();
                });

        lenient().when(supplierPaymentAllocationRepository.saveAll(any()))
                .thenAnswer(inv -> saveAllocations((Iterable<SupplierPaymentAllocation>) inv.getArgument(0)));
        lenient().when(supplierPaymentAllocationRepository.saveAllAndFlush(any()))
                .thenAnswer(inv -> saveAllocations((Iterable<SupplierPaymentAllocation>) inv.getArgument(0)));
        lenient().when(supplierPaymentAllocationRepository.findByVoucherIdAndStatus(any(), any()))
                .thenAnswer(inv -> {
                    UUID vId = inv.getArgument(0);
                    SupplierAllocationStatus st = inv.getArgument(1);
                    return supplierAllocationStore.values().stream()
                            .filter(a -> Objects.equals(vId, a.getVoucherId()) && a.getStatus() == st)
                            .toList();
                });
        lenient().when(supplierPaymentAllocationRepository.findByVoucherIdInAndStatus(anyCollection(), any()))
                .thenAnswer(inv -> {
                    Collection<UUID> vIds = inv.getArgument(0);
                    SupplierAllocationStatus st = inv.getArgument(1);
                    return supplierAllocationStore.values().stream()
                            .filter(a -> vIds.contains(a.getVoucherId()) && a.getStatus() == st)
                            .toList();
                });
        lenient().when(supplierPaymentAllocationRepository.findBySupplierInvoiceIdAndStatus(any(), any()))
                .thenAnswer(inv -> {
                    UUID invId = inv.getArgument(0);
                    SupplierAllocationStatus st = inv.getArgument(1);
                    return supplierAllocationStore.values().stream()
                            .filter(a -> Objects.equals(invId, a.getSupplierInvoiceId()) && a.getStatus() == st)
                            .toList();
                });
        lenient().when(supplierPaymentAllocationRepository.findBySupplierInvoiceIdInAndStatus(anyCollection(), any()))
                .thenAnswer(inv -> {
                    Collection<UUID> invIds = inv.getArgument(0);
                    SupplierAllocationStatus st = inv.getArgument(1);
                    return supplierAllocationStore.values().stream()
                            .filter(a -> invIds.contains(a.getSupplierInvoiceId()) && a.getStatus() == st)
                            .toList();
                });
        lenient().when(supplierPaymentAllocationRepository.sumActivePaymentDiscountsBetween(any(), any()))
                .thenAnswer(inv -> {
                    LocalDate from = inv.getArgument(0);
                    LocalDate to = inv.getArgument(1);
                    return supplierAllocationStore.values().stream()
                            .filter(a -> a.getStatus() == SupplierAllocationStatus.ACTIVE)
                            .filter(a -> {
                                PaymentVoucher v = voucherStore.get(a.getVoucherId());
                                return v != null
                                        && v.getStatus() == PaymentVoucherStatus.PAID
                                        && v.getVoucherDate() != null
                                        && !v.getVoucherDate().isBefore(from)
                                        && !v.getVoucherDate().isAfter(to);
                            })
                            .map(SupplierPaymentAllocation::getDiscountAmount)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                });

        // Customer, Order, OrderItem
        lenient().when(customerRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(customerStore.get(inv.getArgument(0))));
        lenient().when(customerRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(customerStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(orderRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(orderStore.get(inv.getArgument(0))));
        lenient().when(orderRepository.findByIdForUpdate(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(orderStore.get(inv.getArgument(0))));
        lenient().when(orderRepository.findAllById(any()))
                .thenAnswer(inv -> collectByIds(orderStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(orderRepository.findAll(any(Specification.class)))
                .thenAnswer(inv -> new ArrayList<>(orderStore.values()));
        lenient().when(orderItemRepository.findByOrderId(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID oId = inv.getArgument(0);
                    return orderItemStore.values().stream().filter(oi -> Objects.equals(oId, oi.getOrderId())).toList();
                });
        lenient().when(orderItemRepository.findByOrderIdIn(anyCollection()))
                .thenAnswer(inv -> {
                    Collection<UUID> oIds = inv.getArgument(0);
                    return orderItemStore.values().stream().filter(oi -> oIds.contains(oi.getOrderId())).toList();
                });

        // SalesInvoice & UC-28 compliance
        lenient().when(salesInvoiceRepository.saveAndFlush(any(SalesInvoice.class)))
                .thenAnswer(inv -> {
                    SalesInvoice si = inv.getArgument(0);
                    if (si.getCreatedAt() == null) si.prePersist();
                    salesInvoiceStore.put(si.getInvoiceId(), si);
                    return si;
                });
        lenient().when(salesInvoiceRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(salesInvoiceStore.get(inv.getArgument(0))));
        lenient().when(salesInvoiceRepository.findByInvoiceIdForUpdate(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(salesInvoiceStore.get(inv.getArgument(0))));
        lenient().when(salesInvoiceRepository.findByInvoiceIdIn(anyCollection()))
                .thenAnswer(inv -> collectByIds(salesInvoiceStore, (Iterable<UUID>) inv.getArgument(0)));
        lenient().when(salesInvoiceRepository.findByOrderIdOrderByBatchNoAscCreatedAtAsc(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID oId = inv.getArgument(0);
                    return salesInvoiceStore.values().stream()
                            .filter(si -> Objects.equals(oId, si.getOrderId()))
                            .sorted(Comparator.comparing(SalesInvoice::getBatchNo, Comparator.nullsLast(Comparator.naturalOrder()))
                                    .thenComparing(SalesInvoice::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                            .toList();
                });
        lenient().when(salesInvoiceRepository.findAll())
                .thenAnswer(inv -> new ArrayList<>(salesInvoiceStore.values()));
        lenient().when(salesInvoiceRepository.findAll(any(Specification.class)))
                .thenAnswer(inv -> new ArrayList<>(salesInvoiceStore.values()));
        lenient().when(salesInvoiceRepository.countPendingElectronicLink())
                .thenAnswer(inv -> salesInvoiceStore.values().stream()
                        .filter(si -> "ISSUED".equalsIgnoreCase(si.getStatus()) || "DISPATCHED".equalsIgnoreCase(si.getStatus()))
                        .filter(si -> si.getProviderInvoiceId() == null || si.getProviderInvoiceId().isBlank() || si.getSignedAt() == null)
                        .count());

        lenient().when(salesInvoiceItemRepository.saveAllAndFlush(anyList()))
                .thenAnswer(inv -> {
                    List<SalesInvoiceItem> list = new ArrayList<>();
                    for (SalesInvoiceItem item : (Iterable<SalesInvoiceItem>) inv.getArgument(0)) {
                        item.prePersist();
                        salesInvoiceItemStore.put(item.getInvoiceItemId(), item);
                        list.add(item);
                    }
                    return list;
                });
        lenient().when(salesInvoiceItemRepository.findByInvoiceIdOrderByInvoiceItemIdAsc(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID iId = inv.getArgument(0);
                    return salesInvoiceItemStore.values().stream()
                            .filter(sii -> Objects.equals(iId, sii.getInvoiceId()))
                            .sorted(Comparator.comparing(SalesInvoiceItem::getInvoiceItemId))
                            .toList();
                });

        lenient().when(eInvoiceErrorNoticeRepository.saveAndFlush(any(EInvoiceErrorNotice.class)))
                .thenAnswer(inv -> {
                    EInvoiceErrorNotice n = inv.getArgument(0);
                    if (n.getCreatedAt() == null) n.prePersist();
                    else n.preUpdate();
                    errorNoticeStore.put(n.getNoticeId(), n);
                    return n;
                });
        lenient().when(eInvoiceErrorNoticeRepository.findByOriginalInvoiceIdOrderByCreatedAtDesc(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID origId = inv.getArgument(0);
                    return errorNoticeStore.values().stream()
                            .filter(n -> Objects.equals(origId, n.getOriginalInvoiceId()))
                            .sorted(Comparator.comparing(EInvoiceErrorNotice::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                            .toList();
                });
        lenient().when(eInvoiceErrorNoticeRepository.findByResultingInvoiceIdOrderByCreatedAtDesc(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID resId = inv.getArgument(0);
                    return errorNoticeStore.values().stream()
                            .filter(n -> Objects.equals(resId, n.getResultingInvoiceId()))
                            .sorted(Comparator.comparing(EInvoiceErrorNotice::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                            .toList();
                });

        lenient().when(eInvoiceIntegrationLogRepository.saveAndFlush(any(EInvoiceIntegrationLog.class)))
                .thenAnswer(inv -> {
                    EInvoiceIntegrationLog logEntry = inv.getArgument(0);
                    logEntry.prePersist();
                    integrationLogStore.put(logEntry.getLogId(), logEntry);
                    return logEntry;
                });
        lenient().when(eInvoiceIntegrationLogRepository.findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
                        any(), anyString(), any(), anyString()))
                .thenAnswer(inv -> {
                    UUID iId = inv.getArgument(0);
                    String action = inv.getArgument(1);
                    UUID key = inv.getArgument(2);
                    String status = inv.getArgument(3);
                    return integrationLogStore.values().stream()
                            .filter(l -> Objects.equals(iId, l.getInvoiceId())
                                    && Objects.equals(action, l.getActionName())
                                    && Objects.equals(key, l.getIdempotencyKey())
                                    && Objects.equals(status, l.getStatus()))
                            .findFirst();
                });
        lenient().when(eInvoiceIntegrationLogRepository.findByInvoiceIdOrderByCreatedAtDesc(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID iId = inv.getArgument(0);
                    return integrationLogStore.values().stream()
                            .filter(l -> Objects.equals(iId, l.getInvoiceId()))
                            .sorted(Comparator.comparing(EInvoiceIntegrationLog::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                            .toList();
                });
        lenient().when(eInvoiceIntegrationLogRepository.countByStatus(anyString()))
                .thenAnswer(inv -> {
                    String st = inv.getArgument(0);
                    return integrationLogStore.values().stream().filter(l -> st.equals(l.getStatus())).count();
                });

        lenient().when(orderModificationRequestRepository.existsByOrderIdAndRequestStatusIn(any(), anyCollection()))
                .thenReturn(false);
    }

    private PaymentVoucher saveVoucher(PaymentVoucher v) {
        if (v.getCreatedAt() == null) v.prePersist();
        else v.preUpdate();
        voucherStore.put(v.getVoucherId(), v);
        return v;
    }

    private Transaction saveTransaction(Transaction tx) {
        if (tx.getCreatedAt() == null) tx.prePersist();
        transactionStore.put(tx.getTransactionId(), tx);
        return tx;
    }

    private List<SupplierPaymentAllocation> saveAllocations(Iterable<SupplierPaymentAllocation> items) {
        List<SupplierPaymentAllocation> list = new ArrayList<>();
        for (SupplierPaymentAllocation alloc : items) {
            if (alloc.getCreatedAt() == null) alloc.prePersist();
            supplierAllocationStore.put(alloc.getAllocationId(), alloc);
            list.add(alloc);
        }
        return list;
    }

    private static <T> List<T> collectByIds(Map<UUID, T> store, Iterable<UUID> ids) {
        List<T> result = new ArrayList<>();
        if (ids == null) return result;
        for (UUID id : ids) {
            T val = store.get(id);
            if (val != null) result.add(val);
        }
        return result;
    }

    // =========================================================================
    // 1. RBAC ANNOTATION SECURITY AUDIT (REFLECTION + SPEL EVALUATION)
    // =========================================================================

    @Nested
    @DisplayName("1. RBAC Annotation Security Audit (Reflection Test)")
    class RbacAnnotationSecurityAuditTests {

        private static final List<String> ALL_ROLES = List.of(
                "SHOP_OWNER", "ACCOUNTANT", "SALES_STAFF", "SHIPPER", "CUSTOMER");

        private final ExpressionParser spelParser = new SpelExpressionParser();

        @Test
        @DisplayName("1a. All accounting & UC-28 endpoints declare explicit @PreAuthorize and strictly enforce SHOP_OWNER / ACCOUNTANT separation")
        void inspectAllFinanceAndUc28EndpointsForRbacCompliance() {
            List<Class<?>> accountingControllers = List.of(
                    PaymentVoucherController.class,
                    AccountsPayableController.class,
                    AccountingDashboardController.class,
                    FinancialReportController.class);

            for (Class<?> controller : accountingControllers) {
                for (Method method : controller.getDeclaredMethods()) {
                    if (!isHttpHandler(method)) {
                        continue;
                    }
                    String expr = resolveEffectivePreAuthorize(controller, method);
                    assertThat(expr)
                            .as("Endpoint %s#%s must have effective @PreAuthorize", controller.getSimpleName(), method.getName())
                            .isNotBlank();

                    // SHIPPER and CUSTOMER must NEVER be permitted on any accounting endpoint
                    assertThat(permitsRole(expr, "SHIPPER"))
                            .as("%s#%s must reject SHIPPER", controller.getSimpleName(), method.getName())
                            .isFalse();
                    assertThat(permitsRole(expr, "CUSTOMER"))
                            .as("%s#%s must reject CUSTOMER", controller.getSimpleName(), method.getName())
                            .isFalse();

                    // SALES_STAFF must NEVER be permitted on Dashboard, Financial Reports, AP, or Payment Voucher writes
                    if (controller == AccountingDashboardController.class
                            || controller == FinancialReportController.class
                            || controller == AccountsPayableController.class
                            || isWriteEndpoint(method)) {
                        assertThat(permitsRole(expr, "SALES_STAFF"))
                                .as("%s#%s must reject SALES_STAFF", controller.getSimpleName(), method.getName())
                                .isFalse();
                    }

                    // Only PaymentVoucherController#findByRefundTransactionId (read-only lookup for order mod UI) permits SALES_STAFF
                    if (controller == PaymentVoucherController.class
                            && !"findByRefundTransactionId".equals(method.getName())) {
                        assertThat(permitsRole(expr, "SALES_STAFF"))
                                .as("PaymentVoucherController#%s must reject SALES_STAFF", method.getName())
                                .isFalse();
                    }
                }
            }

            // Strictly SHOP_OWNER only: voidVoucher & approveDiscrepancy (plus cash-account creation/update)
            assertOnlyRolesPermitted(PaymentVoucherController.class, "voidVoucher", Set.of("SHOP_OWNER"));
            assertOnlyRolesPermitted(PaymentVoucherController.class, "createCashAccount", Set.of("SHOP_OWNER"));
            assertOnlyRolesPermitted(PaymentVoucherController.class, "updateCashAccount", Set.of("SHOP_OWNER"));
            assertOnlyRolesPermitted(AccountsPayableController.class, "approveDiscrepancy", Set.of("SHOP_OWNER"));

            // SalesInvoiceController UC-28 endpoints audit
            for (Method method : SalesInvoiceController.class.getDeclaredMethods()) {
                if (!isHttpHandler(method)) {
                    continue;
                }
                String expr = resolveEffectivePreAuthorize(SalesInvoiceController.class, method);
                assertThat(expr)
                        .as("SalesInvoiceController#%s must have @PreAuthorize", method.getName())
                        .isNotBlank();
            }

            // UC-28 write operations: strictly Accountant only for tax signing / 04SS / adjust-replace / manual link
            assertOnlyRolesPermitted(SalesInvoiceController.class, "issueElectronicInvoice", Set.of("ACCOUNTANT"));
            assertOnlyRolesPermitted(SalesInvoiceController.class, "submitNotice04Ss", Set.of("ACCOUNTANT"));
            assertOnlyRolesPermitted(SalesInvoiceController.class, "adjustOrReplaceEInvoice", Set.of("ACCOUNTANT"));
            assertOnlyRolesPermitted(SalesInvoiceController.class, "linkElectronicInvoice", Set.of("ACCOUNTANT"));

            // UC-28 email & compliance history: Accountant or Shop Owner (never Sales Staff, Shipper, Customer)
            assertOnlyRolesPermitted(SalesInvoiceController.class, "sendElectronicInvoiceEmail", Set.of("ACCOUNTANT", "SHOP_OWNER"));
            assertOnlyRolesPermitted(SalesInvoiceController.class, "getEInvoiceHistory", Set.of("ACCOUNTANT", "SHOP_OWNER"));

            // Modification-request linked error notices read endpoint: Accountant, Shop Owner, Sales Staff (never Shipper, Customer)
            assertOnlyRolesPermitted(SalesInvoiceController.class, "getNoticesByModificationRequest",
                    Set.of("ACCOUNTANT", "SHOP_OWNER", "SALES_STAFF"));

            // CustomerDebtController new UC-13.7 reconciliation minutes & owner-only overrides
            assertOnlyRolesPermitted(CustomerDebtController.class, "exportReconciliationMinutes",
                    Set.of("ACCOUNTANT", "SHOP_OWNER"));
            assertOnlyRolesPermitted(CustomerDebtController.class, "approveOverride", Set.of("SHOP_OWNER"));
            assertOnlyRolesPermitted(CustomerDebtController.class, "block", Set.of("SHOP_OWNER"));
            assertOnlyRolesPermitted(CustomerDebtController.class, "restore", Set.of("SHOP_OWNER"));
        }

        private void assertOnlyRolesPermitted(Class<?> controller, String methodName, Set<String> expectedAllowed) {
            Method target = findSingleMethod(controller, methodName);
            String expr = resolveEffectivePreAuthorize(controller, target);
            assertThat(expr).as("%s#%s must have @PreAuthorize", controller.getSimpleName(), methodName).isNotBlank();

            for (String role : ALL_ROLES) {
                boolean shouldAllow = expectedAllowed.contains(role);
                assertThat(permitsRole(expr, role))
                        .as("%s#%s (%s) role=%s expected=%s",
                                controller.getSimpleName(), methodName, expr, role, shouldAllow)
                        .isEqualTo(shouldAllow);
            }
        }

        private Method findSingleMethod(Class<?> controller, String methodName) {
            List<Method> matches = new ArrayList<>();
            for (Method m : controller.getDeclaredMethods()) {
                if (m.getName().equals(methodName)) {
                    matches.add(m);
                }
            }
            assertThat(matches).as("Expected single method %s on %s", methodName, controller.getSimpleName()).hasSize(1);
            return matches.getFirst();
        }

        private boolean isHttpHandler(Method method) {
            return AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class);
        }

        private boolean isWriteEndpoint(Method method) {
            return AnnotatedElementUtils.hasAnnotation(method, PostMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, PutMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, PatchMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, DeleteMapping.class);
        }

        private String resolveEffectivePreAuthorize(Class<?> controller, Method method) {
            PreAuthorize onMethod = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
            if (onMethod != null) {
                return onMethod.value();
            }
            PreAuthorize onClass = AnnotatedElementUtils.findMergedAnnotation(controller, PreAuthorize.class);
            return onClass != null ? onClass.value() : null;
        }

        private boolean permitsRole(String preAuthorizeExpr, String role) {
            StandardEvaluationContext context = new StandardEvaluationContext(new RoleEvaluationRoot(role));
            Boolean result = spelParser.parseExpression(preAuthorizeExpr).getValue(context, Boolean.class);
            return Boolean.TRUE.equals(result);
        }
    }

    public static final class RoleEvaluationRoot {
        private final String currentRole;

        public RoleEvaluationRoot(String currentRole) {
            this.currentRole = currentRole;
        }

        public boolean hasRole(String role) {
            return currentRole.equals(role);
        }

        public boolean hasAnyRole(String... roles) {
            for (String role : roles) {
                if (currentRole.equals(role)) {
                    return true;
                }
            }
            return false;
        }
    }

    // =========================================================================
    // 2. END-TO-END CUSTOMER REFUND LOOP (UC-11.8/11.9 -> UC-26 -> UC-25.1)
    // =========================================================================

    @Nested
    @DisplayName("2. End-to-End Customer Refund Loop (UC-11.8/11.9 -> UC-26 -> UC-25.1)")
    class CustomerRefundEndToEndLoopTests {

        @Test
        @DisplayName("2. Creates PENDING refund -> Paid voucher verifies refund & records UC-25.1 settlement -> SHOP_OWNER void restores balance, PENDING status & clears settlement")
        void fullCustomerRefundLifecycleAndVoidReversal() {
            LocalDate today = LocalDate.now(VIETNAM_ZONE);
            UUID orderId = UUID.randomUUID();
            UUID invoiceId = UUID.randomUUID();
            UUID receiptTxId = UUID.randomUUID();

            orderStore.put(orderId, Order.builder()
                    .orderId(orderId)
                    .orderCode("ORD-REFUND-001")
                    .customerId(customerId)
                    .orderChannel("DIRECT_SALES")
                    .orderStatus("PROCESSING")
                    .paymentStatus("PAID")
                    .orderDate(today.atTime(9, 0).atZone(VIETNAM_ZONE).toOffsetDateTime())
                    .subtotal(new BigDecimal("10000000.00"))
                    .totalAmount(new BigDecimal("10000000.00"))
                    .build());

            transactionStore.put(receiptTxId, Transaction.builder()
                    .transactionId(receiptTxId)
                    .transactionCode("PT-202612-001")
                    .transactionType("RECEIPT")
                    .category("ORDER_PAYMENT")
                    .customerId(customerId)
                    .orderId(orderId)
                    .amount(new BigDecimal("10000000.00"))
                    .paymentMethod("BANK_TRANSFER")
                    .status("VERIFIED")
                    .transactionDate(today.atTime(9, 30).atZone(VIETNAM_ZONE).toOffsetDateTime())
                    .approvedAt(today.atTime(9, 35).atZone(VIETNAM_ZONE).toOffsetDateTime())
                    .createdBy(accountant1Id)
                    .createdAt(today.atTime(9, 30).atZone(VIETNAM_ZONE).toOffsetDateTime())
                    .build());

            OffsetDateTime signedAt = today.atTime(8, 30).atZone(VIETNAM_ZONE).toOffsetDateTime();
            SalesInvoiceDebtDto signedInvoiceDto = new SalesInvoiceDebtDto(
                    invoiceId, orderId, customerId, "INV-REF-001", "1C26TAA", "00001234",
                    signedAt, signedAt, 30, today.plusDays(30), "ISSUED",
                    new BigDecimal("10000000.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                    new BigDecimal("10000000.00"), null, "PROJECT");
            SalesOrderPaymentInfoDto orderPaymentInfo = SalesOrderPaymentInfoDto.builder()
                    .orderId(orderId)
                    .orderCode("ORD-REFUND-001")
                    .customerId(customerId)
                    .orderType("PROJECT")
                    .orderChannel("DIRECT_SALES")
                    .orderStatus("PROCESSING")
                    .paymentStatus("PAID")
                    .totalAmount(new BigDecimal("10000000.00"))
                    .validForPayment(true)
                    .build();

            lenient().when(salesQueryService.getOrderPaymentInfo(orderId)).thenReturn(Optional.of(orderPaymentInfo));
            lenient().when(salesQueryService.lockOrderPaymentInfo(orderId)).thenReturn(Optional.of(orderPaymentInfo));
            lenient().when(salesQueryService.findElectronicallyIntegratedInvoicesByOrderId(orderId))
                    .thenReturn(List.of(signedInvoiceDto));
            lenient().when(salesQueryService.findInvoicesByIds(anyCollection()))
                    .thenReturn(List.of(signedInvoiceDto));

            // Baseline UC-25.1: full 10M available on receipt before refund
            PaymentAllocationTargetsResponse baselineTargets = paymentAllocationService.getTargets(receiptTxId);
            assertThat(baselineTargets.remainingAmount()).isEqualByComparingTo("10000000.00");

            // Step 1 (UC-11.8/11.9): Create pending customer refund of 4M
            UUID refundTxId = paymentSettlementService.createPendingCustomerRefund(
                    new PendingCustomerRefundCommand(
                            customerId, orderId, invoiceId,
                            new BigDecimal("4000000.00"),
                            "Hoàn tiền giảm số lượng đơn hàng",
                            salesStaffId));

            Optional<RefundSettlementView> initialView = paymentSettlementService.findCustomerRefund(refundTxId);
            assertThat(initialView).isPresent();
            assertThat(initialView.get().status()).isEqualTo("PENDING");
            assertThat(initialView.get().amount()).isEqualByComparingTo("4000000.00");

            List<RefundCandidateResponse> candidatesBeforeVoucher = paymentVoucherService.listRefundCandidates();
            assertThat(candidatesBeforeVoucher).hasSize(1);
            assertThat(candidatesBeforeVoucher.getFirst().getRefundTransactionId()).isEqualTo(refundTxId);

            // Step 2 (UC-26): Accountant 1 creates & submits CUSTOMER_REFUND voucher (even requesting isPnlCounted=true -> must force false)
            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse createdVoucher = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.CUSTOMER_REFUND)
                            .payeeType(PayeeType.CUSTOMER)
                            .linkedRefundTransactionId(refundTxId)
                            .cashAccountId(bankAccountId)
                            .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                            .isPnlCounted(true)
                            .voucherDate(today)
                            .amount(new BigDecimal("4000000.00"))
                            .recipientName("Công ty Xây dựng Bách Khoa")
                            .reason("Chi hoàn tiền khách hàng theo yêu cầu điều chỉnh")
                            .submitImmediately(true)
                            .build());

            assertThat(createdVoucher.getStatus()).isEqualTo(PaymentVoucherStatus.PENDING_APPROVAL);
            assertThat(createdVoucher.getIsPnlCounted()).isFalse();
            assertThat(createdVoucher.getDebitAccount()).isEqualTo("131");
            assertThat(createdVoucher.getCreditAccount()).isEqualTo("112");
            assertThat(paymentVoucherService.listRefundCandidates()).isEmpty();

            Optional<PaymentVoucherListItemResponse> linkedLookup = paymentVoucherService.findByRefundTransactionId(refundTxId);
            assertThat(linkedLookup).isPresent();
            assertThat(linkedLookup.get().getVoucherId()).isEqualTo(createdVoucher.getVoucherId());

            // Step 3 (UC-26): Accountant 2 approves -> Accountant 1 confirms paid
            actAs(accountant2Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse approvedVoucher = paymentVoucherService.approveVoucher(createdVoucher.getVoucherId());
            assertThat(approvedVoucher.getStatus()).isEqualTo(PaymentVoucherStatus.APPROVED);

            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse paidVoucher = paymentVoucherService.confirmPaid(
                    createdVoucher.getVoucherId(),
                    ConfirmVoucherPaidRequest.builder()
                            .bankReferenceNo("UNC-REFUND-20261205")
                            .paidDate(today)
                            .build());

            assertThat(paidVoucher.getStatus()).isEqualTo(PaymentVoucherStatus.PAID);
            assertThat(paidVoucher.getVoucherCode()).startsWith("PC-");
            assertThat(cashAccountStore.get(bankAccountId).getCurrentBalance()).isEqualByComparingTo("46000000.00");

            // Verify refund transaction transitioned to VERIFIED
            Optional<RefundSettlementView> verifiedView = paymentSettlementService.findCustomerRefund(refundTxId);
            assertThat(verifiedView).isPresent();
            assertThat(verifiedView.get().status()).isEqualTo("VERIFIED");

            // Verify PaymentReceiptRefundSettlement is recorded against receiptTxId & UC-25.1 queue reduces to 6M
            List<PaymentReceiptRefundSettlement> settlementsAfterPay =
                    paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(List.of(receiptTxId));
            assertThat(settlementsAfterPay).hasSize(1);
            assertThat(settlementsAfterPay.getFirst().getRefundTransactionId()).isEqualTo(refundTxId);
            assertThat(settlementsAfterPay.getFirst().getSettledAmount()).isEqualByComparingTo("4000000.00");

            PaymentAllocationTargetsResponse targetsAfterRefund = paymentAllocationService.getTargets(receiptTxId);
            assertThat(targetsAfterRefund.remainingAmount()).isEqualByComparingTo("6000000.00");

            // UC-25.1 must block allocating more than the 6M remaining (refunded 4M cannot return to allocation queue)
            CreatePaymentAllocationRequest overAllocateReq = CreatePaymentAllocationRequest.builder()
                    .allocationRequestId(UUID.randomUUID())
                    .reason("Attempt over-allocation ignoring refund settlement")
                    .allocations(List.of(PaymentAllocationLineRequest.builder()
                            .invoiceId(invoiceId)
                            .allocatedAmount(new BigDecimal("7000000.00"))
                            .build()))
                    .build();
            assertThatThrownBy(() -> paymentAllocationService.allocate(receiptTxId, overAllocateReq, accountant1Id))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(PaymentAllocationErrorCode.RECEIPT_BALANCE_EXCEEDED);

            // Dashboard confirms pendingRefundCount = 0
            AccountingDashboardOverviewResponse dashAfterPay =
                    accountingDashboardService.getOverview(today.withDayOfMonth(1), today, null, null);
            assertThat(dashAfterPay.pendingRefundCount()).isZero();

            // Step 4: SHOP_OWNER voids the refund voucher -> balance restored, refund reverts to PENDING, settlement cleared
            actAs(shopOwnerId, "SHOP_OWNER");
            PaymentVoucherDetailResponse voidedVoucher = paymentVoucherService.voidVoucher(
                    paidVoucher.getVoucherId(),
                    VoucherActionReasonRequest.builder().reason("Chuyển nhầm tài khoản thụ hưởng").build());

            assertThat(voidedVoucher.getStatus()).isEqualTo(PaymentVoucherStatus.VOIDED);
            assertThat(cashAccountStore.get(bankAccountId).getCurrentBalance()).isEqualByComparingTo("50000000.00");

            Optional<RefundSettlementView> revertedView = paymentSettlementService.findCustomerRefund(refundTxId);
            assertThat(revertedView).isPresent();
            assertThat(revertedView.get().status()).isEqualTo("PENDING");

            assertThat(paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(List.of(receiptTxId)))
                    .isEmpty();
            assertThat(paymentAllocationService.getTargets(receiptTxId).remainingAmount())
                    .isEqualByComparingTo("10000000.00");
            assertThat(paymentVoucherService.listRefundCandidates())
                    .extracting(RefundCandidateResponse::getRefundTransactionId)
                    .containsExactly(refundTxId);
        }
    }

    // =========================================================================
    // 3. END-TO-END 3-WAY MATCH -> AP PAYMENT -> P&L INTEGRITY (UC-27 -> UC-26 -> UC-24)
    // =========================================================================

    @Nested
    @DisplayName("3. End-to-End 3-Way Match -> AP Payment -> P&L Integrity (UC-27 -> UC-26 -> UC-24)")
    class ThreeWayMatchToApPaymentAndPnlIntegrityTests {

        @Test
        @DisplayName("3. MISMATCHED blocked in AP & PV -> MATCHED paid updates AP to PAID & excludes from P&L line 24 -> OPERATING_EXPENSE enters line 24")
        void endToEndThreeWayMatchPaymentAndPnlIntegrity() {
            LocalDate today = LocalDate.now(VIETNAM_ZONE);
            LocalDate from = today.withDayOfMonth(1);

            UUID variantId = UUID.randomUUID();
            variantStore.put(variantId, ProductVariant.builder()
                    .variantId(variantId)
                    .productId(UUID.randomUUID())
                    .sku("TOTO-CW88")
                    .variantName("Bồn cầu 1 khối TOTO CW88")
                    .unit("Cái")
                    .costPrice(new BigDecimal("3000000.00"))
                    .sellingPrice(new BigDecimal("7000000.00"))
                    .status(VariantStatus.ACTIVE)
                    .build());

            // PO1 + GRN1 for 2 units @ 5,000,000
            UUID po1Id = UUID.randomUUID();
            UUID po1ItemId = UUID.randomUUID();
            PurchaseOrder po1 = PurchaseOrder.builder()
                    .purchaseOrderId(po1Id)
                    .poCode("PO-QA-001")
                    .supplierId(supplierId)
                    .status(PurchaseOrderStatus.CONFIRMED)
                    .orderDate(today.minusDays(2))
                    .totalAmount(new BigDecimal("10000000.00"))
                    .createdBy(accountant1Id)
                    .build();
            poStore.put(po1Id, po1);
            poItemStore.put(po1ItemId, PurchaseOrderItem.builder()
                    .purchaseOrderItemId(po1ItemId)
                    .purchaseOrder(po1)
                    .variantId(variantId)
                    .sku("TOTO-CW88")
                    .productName("Bồn cầu 1 khối TOTO CW88")
                    .unit("Cái")
                    .quantityOrdered(new BigDecimal("2.00"))
                    .quantityReceived(new BigDecimal("2.00"))
                    .unitCost(new BigDecimal("5000000.00"))
                    .build());

            UUID grn1Id = UUID.randomUUID();
            grnStore.put(grn1Id, GoodsReceipt.builder()
                    .goodsReceiptId(grn1Id)
                    .receiptCode("GRN-QA-001")
                    .purchaseOrderId(po1Id)
                    .status("CONFIRMED")
                    .receiptDate(today.minusDays(1))
                    .totalAmount(new BigDecimal("10000000.00"))
                    .createdBy(accountant1Id)
                    .build());
            grnItemStore.put(UUID.randomUUID(), GoodsReceiptItem.builder()
                    .goodsReceiptItemId(UUID.randomUUID())
                    .goodsReceiptId(grn1Id)
                    .purchaseOrderItemId(po1ItemId)
                    .variantId(variantId)
                    .unit("Cái")
                    .quantity(new BigDecimal("2.00"))
                    .unitCost(new BigDecimal("5000000.00"))
                    .lineTotal(new BigDecimal("10000000.00"))
                    .build());

            // PO2 + GRN2 for MISMATCHED invoice isolation (2 units @ 5,000,000)
            UUID po2Id = UUID.randomUUID();
            UUID po2ItemId = UUID.randomUUID();
            PurchaseOrder po2 = PurchaseOrder.builder()
                    .purchaseOrderId(po2Id)
                    .poCode("PO-QA-002")
                    .supplierId(supplierId)
                    .status(PurchaseOrderStatus.CONFIRMED)
                    .orderDate(today.minusDays(2))
                    .totalAmount(new BigDecimal("10000000.00"))
                    .createdBy(accountant1Id)
                    .build();
            poStore.put(po2Id, po2);
            poItemStore.put(po2ItemId, PurchaseOrderItem.builder()
                    .purchaseOrderItemId(po2ItemId)
                    .purchaseOrder(po2)
                    .variantId(variantId)
                    .sku("TOTO-CW88")
                    .productName("Bồn cầu 1 khối TOTO CW88")
                    .unit("Cái")
                    .quantityOrdered(new BigDecimal("2.00"))
                    .quantityReceived(new BigDecimal("2.00"))
                    .unitCost(new BigDecimal("5000000.00"))
                    .build());

            UUID grn2Id = UUID.randomUUID();
            grnStore.put(grn2Id, GoodsReceipt.builder()
                    .goodsReceiptId(grn2Id)
                    .receiptCode("GRN-QA-002")
                    .purchaseOrderId(po2Id)
                    .status("CONFIRMED")
                    .receiptDate(today.minusDays(1))
                    .totalAmount(new BigDecimal("10000000.00"))
                    .createdBy(accountant1Id)
                    .build());
            grnItemStore.put(UUID.randomUUID(), GoodsReceiptItem.builder()
                    .goodsReceiptItemId(UUID.randomUUID())
                    .goodsReceiptId(grn2Id)
                    .purchaseOrderItemId(po2ItemId)
                    .variantId(variantId)
                    .unit("Cái")
                    .quantity(new BigDecimal("2.00"))
                    .unitCost(new BigDecimal("5000000.00"))
                    .lineTotal(new BigDecimal("10000000.00"))
                    .build());

            // 1. Create MISMATCHED SupplierInvoice (price mismatch: 5,500,000 vs PO 5,000,000)
            SupplierInvoiceDetailResponse mismatchedInvoice = accountsPayableService.createSupplierInvoice(
                    CreateSupplierInvoiceRequest.builder()
                            .supplierId(supplierId)
                            .purchaseOrderId(po2Id)
                            .supplierInvoiceNo("INV-MISMATCH-01")
                            .invoiceSymbol("1C26TOTO")
                            .invoiceDate(today)
                            .items(List.of(SupplierInvoiceItemRequest.builder()
                                    .purchaseOrderItemId(po2ItemId)
                                    .variantId(variantId)
                                    .invoicedQty(new BigDecimal("2.00"))
                                    .invoicedUnitCost(new BigDecimal("5500000.00"))
                                    .vatRate(BigDecimal.ZERO)
                                    .build()))
                            .build(),
                    accountant1Id);

            assertThat(mismatchedInvoice.matchingStatus()).isEqualTo(ThreeWayMatchStatus.MISMATCHED);
            assertThat(mismatchedInvoice.items().getFirst().lineMatchStatus()).isEqualTo(LineMatchStatus.PRICE_MISMATCH);

            // 2a. Blocked in AccountsPayableServiceImpl.proposePaymentVoucher (SPECIFIC & FIFO)
            ProposeSupplierPaymentVoucherRequest proposeBlockedSpecific = ProposeSupplierPaymentVoucherRequest.builder()
                    .supplierId(supplierId)
                    .cashAccountId(bankAccountId)
                    .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                    .allocationMode("SPECIFIC")
                    .specificLines(List.of(ProposedInvoicePaymentLineRequest.builder()
                            .supplierInvoiceId(mismatchedInvoice.supplierInvoiceId())
                            .allocatedAmount(new BigDecimal("11000000.00"))
                            .build()))
                    .build();
            assertThatThrownBy(() -> accountsPayableService.proposePaymentVoucher(proposeBlockedSpecific, accountant1Id))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH);

            ProposeSupplierPaymentVoucherRequest proposeBlockedFifo = ProposeSupplierPaymentVoucherRequest.builder()
                    .supplierId(supplierId)
                    .cashAccountId(bankAccountId)
                    .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                    .allocationMode("FIFO")
                    .totalPayAmount(new BigDecimal("11000000.00"))
                    .build();
            assertThatThrownBy(() -> accountsPayableService.proposePaymentVoucher(proposeBlockedFifo, accountant1Id))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH);

            // 2b. Blocked in PaymentVoucherServiceImpl.createVoucher
            actAs(accountant1Id, "ACCOUNTANT");
            CreatePaymentVoucherRequest directVoucherBlocked = CreatePaymentVoucherRequest.builder()
                    .idempotencyKey(UUID.randomUUID())
                    .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                    .payeeType(PayeeType.SUPPLIER)
                    .supplierId(supplierId)
                    .cashAccountId(bankAccountId)
                    .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                    .voucherDate(today)
                    .amount(new BigDecimal("11000000.00"))
                    .recipientName("Công ty TNHH TOTO Việt Nam")
                    .reason("Thử trả hóa đơn lệch 3 chiều")
                    .supplierAllocations(List.of(VoucherSupplierAllocationItemRequest.builder()
                            .supplierInvoiceId(mismatchedInvoice.supplierInvoiceId())
                            .allocatedAmount(new BigDecimal("11000000.00"))
                            .build()))
                    .build();
            assertThatThrownBy(() -> paymentVoucherService.createVoucher(directVoucherBlocked))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH);

            // 3. Create MATCHED SupplierInvoice (2 * 5,000,000 + 10% VAT = 11,000,000)
            SupplierInvoiceDetailResponse matchedInvoice = accountsPayableService.createSupplierInvoice(
                    CreateSupplierInvoiceRequest.builder()
                            .supplierId(supplierId)
                            .purchaseOrderId(po1Id)
                            .supplierInvoiceNo("INV-MATCHED-01")
                            .invoiceSymbol("1C26TOTO")
                            .invoiceDate(today)
                            .items(List.of(SupplierInvoiceItemRequest.builder()
                                    .purchaseOrderItemId(po1ItemId)
                                    .variantId(variantId)
                                    .invoicedQty(new BigDecimal("2.00"))
                                    .invoicedUnitCost(new BigDecimal("5000000.00"))
                                    .vatRate(new BigDecimal("10.00"))
                                    .build()))
                            .build(),
                    accountant1Id);

            assertThat(matchedInvoice.matchingStatus()).isEqualTo(ThreeWayMatchStatus.MATCHED);
            assertThat(matchedInvoice.totalAmount()).isEqualByComparingTo("11000000.00");

            // 4. Propose SUPPLIER_PAYMENT voucher (10,500,000 cash + 500,000 early payment discount = 11,000,000 debt settled)
            ProposedPaymentVoucherResponse proposedApVoucher = accountsPayableService.proposePaymentVoucher(
                    ProposeSupplierPaymentVoucherRequest.builder()
                            .supplierId(supplierId)
                            .cashAccountId(bankAccountId)
                            .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                            .allocationMode("SPECIFIC")
                            .specificLines(List.of(ProposedInvoicePaymentLineRequest.builder()
                                    .supplierInvoiceId(matchedInvoice.supplierInvoiceId())
                                    .allocatedAmount(new BigDecimal("10500000.00"))
                                    .discountAmount(new BigDecimal("500000.00"))
                                    .build()))
                            .submitImmediately(true)
                            .build(),
                    accountant1Id);

            assertThat(proposedApVoucher.status()).isEqualTo(PaymentVoucherStatus.PENDING_APPROVAL);
            assertThat(voucherStore.get(proposedApVoucher.voucherId()).getIsPnlCounted()).isFalse();
            assertThat(voucherStore.get(proposedApVoucher.voucherId()).getDebitAccount()).isEqualTo("331");

            // Accountant 2 approves -> Accountant 1 confirms paid
            actAs(accountant2Id, "ACCOUNTANT");
            paymentVoucherService.approveVoucher(proposedApVoucher.voucherId());

            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse paidApVoucher = paymentVoucherService.confirmPaid(
                    proposedApVoucher.voucherId(),
                    ConfirmVoucherPaidRequest.builder().bankReferenceNo("UNC-AP-001").paidDate(today).build());

            assertThat(paidApVoucher.getStatus()).isEqualTo(PaymentVoucherStatus.PAID);
            assertThat(paidApVoucher.getIsPnlCounted()).isFalse();
            assertThat(cashAccountStore.get(bankAccountId).getCurrentBalance()).isEqualByComparingTo("39500000.00");

            SupplierInvoiceDetailResponse paidApInvoiceDetail =
                    accountsPayableService.getSupplierInvoiceDetail(matchedInvoice.supplierInvoiceId());
            assertThat(paidApInvoiceDetail.paymentStatus()).isEqualTo(SupplierInvoicePaymentStatus.PAID);
            assertThat(paidApInvoiceDetail.paidAmount()).isEqualByComparingTo("11000000.00");
            assertThat(paidApInvoiceDetail.remainingAmount()).isEqualByComparingTo("0.00");

            // Also verify direct PaymentVoucherServiceImpl.createVoucher with SUPPLIER_PAYMENT forces isPnlCounted=false even when requested true, and PAID does not enter P&L line 24
            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse directSupplierVoucher = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                            .payeeType(PayeeType.SUPPLIER)
                            .supplierId(supplierId)
                            .cashAccountId(bankAccountId)
                            .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                            .isPnlCounted(true)
                            .voucherDate(today)
                            .amount(new BigDecimal("1000000.00"))
                            .recipientName("Công ty TNHH TOTO Việt Nam")
                            .reason("Tạm ứng trả trước nhà cung cấp")
                            .submitImmediately(true)
                            .build());
            assertThat(directSupplierVoucher.getIsPnlCounted()).isFalse();
            assertThat(directSupplierVoucher.getDebitAccount()).isEqualTo("331");

            actAs(accountant2Id, "ACCOUNTANT");
            paymentVoucherService.approveVoucher(directSupplierVoucher.getVoucherId());
            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse paidDirectSupplierVoucher = paymentVoucherService.confirmPaid(
                    directSupplierVoucher.getVoucherId(),
                    ConfirmVoucherPaidRequest.builder().bankReferenceNo("UNC-AP-ADV-002").paidDate(today).build());
            assertThat(paidDirectSupplierVoucher.getStatus()).isEqualTo(PaymentVoucherStatus.PAID);
            assertThat(paidDirectSupplierVoucher.getIsPnlCounted()).isFalse();
            assertThat(cashAccountStore.get(bankAccountId).getCurrentBalance()).isEqualByComparingTo("38500000.00");

            // 5. Create & pay an OPERATING_EXPENSE voucher (3,500,000, isPnlCounted = true)
            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse opexDraft = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                            .payeeType(PayeeType.OTHER)
                            .cashAccountId(cashAccountId)
                            .paymentMethod(VoucherPaymentMethod.CASH)
                            .voucherDate(today)
                            .amount(new BigDecimal("3500000.00"))
                            .recipientName("Điện lực TP.HCM")
                            .reason("Tiền điện cửa hàng tháng 12")
                            .submitImmediately(true)
                            .build());
            assertThat(opexDraft.getIsPnlCounted()).isTrue();
            assertThat(opexDraft.getDebitAccount()).isEqualTo("642");

            actAs(accountant2Id, "ACCOUNTANT");
            paymentVoucherService.approveVoucher(opexDraft.getVoucherId());
            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse paidOpexVoucher = paymentVoucherService.confirmPaid(
                    opexDraft.getVoucherId(),
                    ConfirmVoucherPaidRequest.builder().paidDate(today).build());
            assertThat(paidOpexVoucher.getStatus()).isEqualTo(PaymentVoucherStatus.PAID);
            assertThat(cashAccountStore.get(cashAccountId).getCurrentBalance()).isEqualByComparingTo("96500000.00");

            // 6. Add a COMPLETED sales order in the same period (gross=25M, discount=1M, COGS = 2 * 3M = 6M)
            UUID salesOrderId = UUID.randomUUID();
            orderStore.put(salesOrderId, Order.builder()
                    .orderId(salesOrderId)
                    .orderCode("ORD-PNL-001")
                    .customerId(customerId)
                    .orderChannel("COUNTER")
                    .orderStatus("COMPLETED")
                    .paymentStatus("PAID")
                    .orderDate(today.atTime(11, 0).atZone(VIETNAM_ZONE).toOffsetDateTime())
                    .subtotal(new BigDecimal("25000000.00"))
                    .discountAmount(new BigDecimal("1000000.00"))
                    .totalAmount(new BigDecimal("24000000.00"))
                    .build());
            orderItemStore.put(UUID.randomUUID(), OrderItem.builder()
                    .orderItemId(UUID.randomUUID())
                    .orderId(salesOrderId)
                    .variantId(variantId)
                    .sku("TOTO-CW88")
                    .quantity(new BigDecimal("2.00"))
                    .unitPrice(new BigDecimal("12500000.00"))
                    .lineTotal(new BigDecimal("25000000.00"))
                    .build());

            // 7. Verify P&L Integrity (UC-24): SUPPLIER_PAYMENT (10.5M) must NOT inflate line 24; OPERATING_EXPENSE (3.5M) MUST enter line 24
            PnlReportResponse pnl = financialReportService.getPnlReport(from, today);
            assertThat(pnl.grossRevenue()).isEqualByComparingTo("25000000.00");
            assertThat(pnl.revenueDeductions()).isEqualByComparingTo("1000000.00");
            assertThat(pnl.netRevenue()).isEqualByComparingTo("24000000.00");
            assertThat(pnl.costOfGoodsSold()).isEqualByComparingTo("6000000.00");
            assertThat(pnl.grossProfit()).isEqualByComparingTo("18000000.00");
            assertThat(pnl.financialIncome()).isEqualByComparingTo("500000.00");
            assertThat(pnl.operatingExpenses()).isEqualByComparingTo("3500000.00");
            assertThat(pnl.operatingProfit()).isEqualByComparingTo("15000000.00");

            List<PnlDrilldownItemResponse> opexDrilldown = financialReportService.getPnlDrilldown("24", from, today);
            assertThat(opexDrilldown).hasSize(1);
            assertThat(opexDrilldown.getFirst().documentCode()).isEqualTo(paidOpexVoucher.getVoucherCode());
            assertThat(opexDrilldown.getFirst().amount()).isEqualByComparingTo("3500000.00");

            List<PnlDrilldownItemResponse> finIncomeDrilldown = financialReportService.getPnlDrilldown("21", from, today);
            assertThat(finIncomeDrilldown).hasSize(1);
            assertThat(finIncomeDrilldown.getFirst().amount()).isEqualByComparingTo("500000.00");

            AccountingDashboardOverviewResponse overview = accountingDashboardService.getOverview(from, today, null, null);
            assertThat(overview.periodOperatingExpense()).isEqualByComparingTo("3500000.00");
            assertThat(overview.mismatchedSupplierInvoiceCount()).isEqualTo(1L);
            assertThat(overview.totalPayablesAp()).isEqualByComparingTo("11000000.00");
        }
    }

    // =========================================================================
    // 4. GOVERNANCE CONTROLS & VIETNAMESE MONEY TEXT EDGE CASES
    // =========================================================================

    @Nested
    @DisplayName("4. Governance Controls & Legal Compliance")
    class GovernanceAndComplianceControlsTests {

        @Test
        @DisplayName("4a. > 20,000,000 VND requires SHOP_OWNER (exact 20,000,000 allowed for another ACCOUNTANT; 20,000,000.01 & 25,000,000 blocked)")
        void ownerApprovalThresholdEnforcement() {
            LocalDate today = LocalDate.now(VIETNAM_ZONE);

            // Exactly 20,000,000.00 -> does NOT require owner approval
            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse exact20MVoucher = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                            .payeeType(PayeeType.OTHER)
                            .cashAccountId(bankAccountId)
                            .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                            .voucherDate(today)
                            .amount(new BigDecimal("20000000.00"))
                            .recipientName("Chủ mặt bằng")
                            .reason("Tiền thuê mặt bằng đúng ngưỡng 20tr")
                            .submitImmediately(true)
                            .build());
            assertThat(exact20MVoucher.getRequiresOwnerApproval()).isFalse();

            actAs(accountant2Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse approvedExact20M = paymentVoucherService.approveVoucher(exact20MVoucher.getVoucherId());
            assertThat(approvedExact20M.getStatus()).isEqualTo(PaymentVoucherStatus.APPROVED);

            // Over 20,000,000 (20,000,000.01 & 25,000,000.00) -> blocked for ACCOUNTANT, allowed for SHOP_OWNER
            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse justOver20MVoucher = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                            .payeeType(PayeeType.OTHER)
                            .cashAccountId(bankAccountId)
                            .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                            .voucherDate(today)
                            .amount(new BigDecimal("20000000.01"))
                            .recipientName("Chủ mặt bằng")
                            .reason("Vượt ngưỡng 20 triệu đúng 0.01 đồng")
                            .submitImmediately(true)
                            .build());
            assertThat(justOver20MVoucher.getRequiresOwnerApproval()).isTrue();

            actAs(accountant2Id, "ACCOUNTANT");
            assertThatThrownBy(() -> paymentVoucherService.approveVoucher(justOver20MVoucher.getVoucherId()))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(PaymentVoucherErrorCode.OWNER_APPROVAL_REQUIRED);

            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse over20MVoucher = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                            .payeeType(PayeeType.OTHER)
                            .cashAccountId(bankAccountId)
                            .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                            .voucherDate(today)
                            .amount(new BigDecimal("25000000.00"))
                            .recipientName("Chủ mặt bằng")
                            .reason("Tiền thuê mặt bằng quý vượt 20tr")
                            .submitImmediately(true)
                            .build());
            assertThat(over20MVoucher.getRequiresOwnerApproval()).isTrue();

            actAs(accountant2Id, "ACCOUNTANT");
            assertThatThrownBy(() -> paymentVoucherService.approveVoucher(over20MVoucher.getVoucherId()))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(PaymentVoucherErrorCode.OWNER_APPROVAL_REQUIRED);

            actAs(shopOwnerId, "SHOP_OWNER");
            PaymentVoucherDetailResponse ownerApproved = paymentVoucherService.approveVoucher(over20MVoucher.getVoucherId());
            assertThat(ownerApproved.getStatus()).isEqualTo(PaymentVoucherStatus.APPROVED);
            assertThat(ownerApproved.getApprovedBy()).isEqualTo(shopOwnerId);
        }

        @Test
        @DisplayName("4b. Self-approval blocked for ACCOUNTANT (SELF_APPROVAL_FORBIDDEN) but permitted for SHOP_OWNER")
        void selfApprovalBlockedForAccountantAllowedForOwner() {
            LocalDate today = LocalDate.now(VIETNAM_ZONE);

            actAs(accountant1Id, "ACCOUNTANT");
            PaymentVoucherDetailResponse voucherByAcc1 = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.PETTY_CASH)
                            .payeeType(PayeeType.STAFF)
                            .cashAccountId(cashAccountId)
                            .paymentMethod(VoucherPaymentMethod.CASH)
                            .voucherDate(today)
                            .amount(new BigDecimal("1500000.00"))
                            .recipientName("Nhân viên giao nhận")
                            .reason("Tạm ứng chi phí giao nhận")
                            .submitImmediately(true)
                            .build());

            assertThatThrownBy(() -> paymentVoucherService.approveVoucher(voucherByAcc1.getVoucherId()))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(PaymentVoucherErrorCode.SELF_APPROVAL_FORBIDDEN);

            // Different accountant approves -> succeeds
            actAs(accountant2Id, "ACCOUNTANT");
            assertThat(paymentVoucherService.approveVoucher(voucherByAcc1.getVoucherId()).getStatus())
                    .isEqualTo(PaymentVoucherStatus.APPROVED);

            // Shop owner creates and self-approves -> permitted
            actAs(shopOwnerId, "SHOP_OWNER");
            PaymentVoucherDetailResponse ownerVoucher = paymentVoucherService.createVoucher(
                    CreatePaymentVoucherRequest.builder()
                            .idempotencyKey(UUID.randomUUID())
                            .voucherCategory(PaymentVoucherCategory.PETTY_CASH)
                            .payeeType(PayeeType.STAFF)
                            .cashAccountId(cashAccountId)
                            .paymentMethod(VoucherPaymentMethod.CASH)
                            .voucherDate(today)
                            .amount(new BigDecimal("1500000.00"))
                            .recipientName("Nhân viên giao nhận")
                            .reason("Owner tự lập và duyệt phiếu nhỏ")
                            .submitImmediately(true)
                            .build());
            assertThat(paymentVoucherService.approveVoucher(ownerVoucher.getVoucherId()).getStatus())
                    .isEqualTo(PaymentVoucherStatus.APPROVED);
        }

        @Test
        @DisplayName("4c. Decree 70/2025/NĐ-CP: Signed e-invoice (providerInvoiceId != null) cannot be cancelled (SIGNED_EINVOICE_CANCELLATION_FORBIDDEN)")
        void signedElectronicInvoiceCancellationForbidden() {
            UUID orderId = UUID.randomUUID();
            UUID invoiceId = UUID.randomUUID();
            OffsetDateTime now = OffsetDateTime.of(2026, 12, 5, 10, 0, 0, 0, VN_OFFSET);

            orderStore.put(orderId, Order.builder()
                    .orderId(orderId)
                    .orderCode("ORD-EINV-001")
                    .customerId(customerId)
                    .orderChannel("DIRECT_SALES")
                    .orderStatus("PROCESSING")
                    .paymentStatus("UNPAID")
                    .orderDate(now)
                    .subtotal(new BigDecimal("10000000.00"))
                    .totalAmount(new BigDecimal("11000000.00"))
                    .build());

            salesInvoiceStore.put(invoiceId, SalesInvoice.builder()
                    .invoiceId(invoiceId)
                    .invoiceCode("INV-SO-2026-0001-B01")
                    .orderId(orderId)
                    .customerId(customerId)
                    .invoiceType("STORE")
                    .status(SalesInvoiceStatus.ISSUED.name())
                    .issueDate(now)
                    .subtotal(new BigDecimal("10000000.00"))
                    .discountAmount(BigDecimal.ZERO)
                    .taxAmount(new BigDecimal("1000000.00"))
                    .totalAmount(new BigDecimal("11000000.00"))
                    .createdBy(salesStaffId)
                    .createdAt(now)
                    .issuedBy(salesStaffId)
                    .issuedAt(now)
                    .build());

            salesInvoiceItemStore.put(UUID.randomUUID(), SalesInvoiceItem.builder()
                    .invoiceItemId(UUID.randomUUID())
                    .invoiceId(invoiceId)
                    .orderItemId(UUID.randomUUID())
                    .variantId(UUID.randomUUID())
                    .description("Bồn cầu 1 khối TOTO CW88")
                    .quantity(new BigDecimal("2.00"))
                    .unitPrice(new BigDecimal("5000000.00"))
                    .discountAmount(BigDecimal.ZERO)
                    .taxRate(new BigDecimal("10.00"))
                    .lineTotal(new BigDecimal("10000000.00"))
                    .build());

            // Issue e-invoice through real ElectronicInvoiceComplianceServiceImpl -> ManualElectronicInvoiceAdapter -> real SalesInvoiceServiceImpl
            actAs(accountant1Id, "ACCOUNTANT");
            SalesInvoiceResponse signedResponse = eInvoiceComplianceService.issueElectronicInvoice(
                    invoiceId,
                    new IssueElectronicInvoiceRequest(UUID.randomUUID(), "MISA_MEINVOICE", "1C26TAA", false));

            assertThat(signedResponse.getProviderInvoiceId()).isNotBlank();
            assertThat(signedResponse.getSignedAt()).isNotNull();

            // Attempt to cancel the signed invoice -> must throw SIGNED_EINVOICE_CANCELLATION_FORBIDDEN
            actAs(shopOwnerId, "SHOP_OWNER");
            assertThatThrownBy(() -> salesInvoiceService.cancelDraftInvoice(invoiceId))
                    .isInstanceOf(AppException.class)
                    .satisfies(ex -> {
                        AppException appEx = (AppException) ex;
                        assertThat(appEx.getErrorCode()).isEqualTo(EInvoiceErrorCode.SIGNED_EINVOICE_CANCELLATION_FORBIDDEN);
                        assertThat(appEx.getErrorCode().getCode()).isEqualTo("EINV_001");
                    });

            EInvoiceComplianceHistoryResponse history = eInvoiceComplianceService.getComplianceHistory(invoiceId);
            assertThat(history.signedEInvoiceLockedFromCancel()).isTrue();
            assertThat(history.canCancelDraft()).isFalse();

            // Even with providerInvoiceId != null alone (signedAt == null), cancellation is forbidden
            UUID providerIdOnlyInvoiceId = UUID.randomUUID();
            salesInvoiceStore.put(providerIdOnlyInvoiceId, SalesInvoice.builder()
                    .invoiceId(providerIdOnlyInvoiceId)
                    .invoiceCode("INV-SO-2026-0002-B01")
                    .orderId(orderId)
                    .customerId(customerId)
                    .invoiceType("STORE")
                    .status(SalesInvoiceStatus.DRAFT.name())
                    .issueDate(now)
                    .providerCode("MISA_MEINVOICE")
                    .providerInvoiceId("00009999")
                    .signedAt(null)
                    .createdBy(salesStaffId)
                    .createdAt(now)
                    .build());
            assertThatThrownBy(() -> salesInvoiceService.cancelDraftInvoice(providerIdOnlyInvoiceId))
                    .isInstanceOf(AppException.class)
                    .extracting(ex -> ((AppException) ex).getErrorCode())
                    .isEqualTo(EInvoiceErrorCode.SIGNED_EINVOICE_CANCELLATION_FORBIDDEN);
        }

        @Test
        @DisplayName("4d. VietnameseMoneyTextUtils.toVietnameseWords handles 0, 20M, 20.005M, 125.45M and mốt/tư/lăm/lẻ rules")
        void vietnameseMoneyTextUtilsEdgeCases() {
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(BigDecimal.ZERO))
                    .isEqualTo("Không đồng chẵn");
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(null))
                    .isEqualTo("Không đồng chẵn");
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(new BigDecimal("20000000")))
                    .isEqualTo("Hai mươi triệu đồng chẵn");
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(new BigDecimal("20005000")))
                    .isEqualTo("Hai mươi triệu không trăm lẻ năm nghìn đồng chẵn");
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(new BigDecimal("125450000")))
                    .isEqualTo("Một trăm hai mươi lăm triệu bốn trăm năm mươi nghìn đồng chẵn");
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(new BigDecimal("21024015")))
                    .isEqualTo("Hai mươi mốt triệu không trăm hai mươi tư nghìn không trăm mười lăm đồng chẵn");
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(new BigDecimal("1000001")))
                    .isEqualTo("Một triệu không trăm lẻ một đồng chẵn");
            assertThat(VietnameseMoneyTextUtils.toVietnameseWords(new BigDecimal("-50000")))
                    .isEqualTo("Âm năm mươi nghìn đồng chẵn");
        }
    }
}
