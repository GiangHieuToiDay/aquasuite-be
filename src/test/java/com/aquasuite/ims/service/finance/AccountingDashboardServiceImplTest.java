package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.response.AccountingCashflowPointResponse;
import com.aquasuite.ims.dto.finance.response.AccountingCashflowResponse;
import com.aquasuite.ims.dto.finance.response.AccountingDashboardOverviewResponse;
import com.aquasuite.ims.dto.finance.response.AccountingTaskBucketResponse;
import com.aquasuite.ims.dto.finance.response.AccountingTaskCenterResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingPartnerRowResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingReportResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.SmartAccountingAlertItem;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.entity.finance.PaymentInvoiceAllocation;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentAllocationStatus;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.finance.FinancialReportErrorCode;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.repository.finance.CashAccountRepository;
import com.aquasuite.ims.repository.finance.PaymentInvoiceAllocationRepository;
import com.aquasuite.ims.repository.finance.PaymentReceiptRefundSettlementRepository;
import com.aquasuite.ims.repository.finance.PaymentVoucherRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceRepository;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.sales.EInvoiceIntegrationLogRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.service.finance.impl.AccountingDashboardServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountingDashboardServiceImplTest {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Mock private CashAccountRepository cashAccountRepository;
    @Mock private PaymentVoucherRepository paymentVoucherRepository;
    @Mock private SupplierInvoiceRepository supplierInvoiceRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private PaymentInvoiceAllocationRepository paymentInvoiceAllocationRepository;
    @Mock private PaymentReceiptRefundSettlementRepository paymentReceiptRefundSettlementRepository;
    @Mock private SalesInvoiceRepository salesInvoiceRepository;
    @Mock private EInvoiceIntegrationLogRepository eInvoiceIntegrationLogRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private FinancialReportService financialReportService;

    @InjectMocks
    private AccountingDashboardServiceImpl service;

    @Test
    @SuppressWarnings("unchecked")
    void getOverview_aggregatesBalancesAgingPnlCashflowAndSmartAlerts() {
        LocalDate today = LocalDate.now(VN_ZONE);
        LocalDate from = today.withDayOfMonth(1);
        OffsetDateTime todayDt = today.atTime(10, 0).atZone(VN_ZONE).toOffsetDateTime();

        CashAccount cashAcc = CashAccount.builder()
                .cashAccountId(UUID.randomUUID())
                .accountCode("TM-01")
                .accountName("Quỹ tiền mặt chính")
                .accountType(CashAccountType.CASH)
                .currentBalance(new BigDecimal("15000000"))
                .minAlertBalance(new BigDecimal("5000000"))
                .status(CashAccountStatus.ACTIVE)
                .build();
        CashAccount bankLow = CashAccount.builder()
                .cashAccountId(UUID.randomUUID())
                .accountCode("NH-01")
                .accountName("VCB Thanh toán")
                .accountType(CashAccountType.BANK)
                .currentBalance(new BigDecimal("3000000"))
                .minAlertBalance(new BigDecimal("5000000"))
                .status(CashAccountStatus.ACTIVE)
                .build();
        CashAccount bankHealthy = CashAccount.builder()
                .cashAccountId(UUID.randomUUID())
                .accountCode("NH-02")
                .accountName("ACB Dự phòng")
                .accountType(CashAccountType.BANK)
                .currentBalance(new BigDecimal("50000000"))
                .minAlertBalance(new BigDecimal("10000000"))
                .status(CashAccountStatus.ACTIVE)
                .build();

        when(cashAccountRepository.findByStatusOrderByAccountTypeAscIsDefaultDescAccountCodeAsc(CashAccountStatus.ACTIVE))
                .thenReturn(List.of(cashAcc, bankLow, bankHealthy));

        when(financialReportService.getDebtAgingReport("AR", today)).thenReturn(DebtAgingReportResponse.builder()
                .agingType("AR")
                .asOfDate(today)
                .totalPartners(2)
                .totalOpenInvoices(3)
                .totalCurrentAmount(new BigDecimal("28000000"))
                .totalOverdue1To30(new BigDecimal("10000000"))
                .totalOverdue31To60(new BigDecimal("2000000"))
                .totalOverdue61To90(BigDecimal.ZERO)
                .totalOverdueOver90(BigDecimal.ZERO)
                .grandTotalRemaining(new BigDecimal("40000000"))
                .rows(List.of(DebtAgingPartnerRowResponse.builder()
                        .partnerId(UUID.randomUUID())
                        .partnerName("Khách A")
                        .maxOverdueDays(15)
                        .totalRemaining(new BigDecimal("12000000"))
                        .build()))
                .build());

        when(financialReportService.getDebtAgingReport("AP", today)).thenReturn(DebtAgingReportResponse.builder()
                .agingType("AP")
                .asOfDate(today)
                .totalPartners(2)
                .totalOpenInvoices(2)
                .totalCurrentAmount(new BigDecimal("17000000"))
                .totalOverdue1To30(new BigDecimal("8000000"))
                .totalOverdue31To60(BigDecimal.ZERO)
                .totalOverdue61To90(BigDecimal.ZERO)
                .totalOverdueOver90(BigDecimal.ZERO)
                .grandTotalRemaining(new BigDecimal("25000000"))
                .rows(List.of())
                .build());

        when(financialReportService.getPnlReport(from, today)).thenReturn(PnlReportResponse.builder()
                .grossRevenue(new BigDecimal("100000000"))
                .netRevenue(new BigDecimal("95000000"))
                .operatingExpenses(new BigDecimal("20000000"))
                .operatingProfit(new BigDecimal("30000000"))
                .build());

        SupplierInvoice dueSoonInv = SupplierInvoice.builder()
                .supplierInvoiceId(UUID.randomUUID())
                .supplierId(UUID.randomUUID())
                .systemInvoiceCode("HDNCC-01")
                .supplierInvoiceNo("INV-01")
                .dueDate(today.plusDays(3))
                .totalAmount(new BigDecimal("5000000"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.MATCHED)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .build();
        SupplierInvoice overdueInv = SupplierInvoice.builder()
                .supplierInvoiceId(UUID.randomUUID())
                .supplierId(UUID.randomUUID())
                .systemInvoiceCode("HDNCC-02")
                .supplierInvoiceNo("INV-02")
                .dueDate(today.minusDays(5))
                .totalAmount(new BigDecimal("8000000"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.MISMATCHED)
                .discrepancyApproved(false)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .build();

        when(supplierInvoiceRepository.findByStatusAndPaymentStatusNotOrderByDueDateAscInvoiceDateAsc(
                SupplierInvoiceStatus.CONFIRMED, SupplierInvoicePaymentStatus.PAID))
                .thenReturn(List.of(dueSoonInv, overdueInv));
        when(supplierInvoiceRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(overdueInv));

        UUID orderId = UUID.randomUUID();
        Transaction verifiedReceiptToday = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionCode("PT-01")
                .transactionType("RECEIPT")
                .paymentMethod("CASH")
                .status("VERIFIED")
                .orderId(orderId)
                .amount(new BigDecimal("10000000"))
                .approvedAt(todayDt)
                .transactionDate(todayDt)
                .build();

        Transaction pendingTransfer = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionCode("CK-01")
                .transactionType("RECEIPT")
                .paymentMethod("BANK_TRANSFER")
                .status("PENDING")
                .amount(new BigDecimal("3500000"))
                .transactionDate(todayDt)
                .build();

        UUID refundWithoutVoucherId = UUID.randomUUID();
        UUID refundWithActiveVoucherId = UUID.randomUUID();
        Transaction refundOpen = Transaction.builder()
                .transactionId(refundWithoutVoucherId)
                .transactionCode("HT-01")
                .transactionType("EXPENSE")
                .category("CUSTOMER_REFUND")
                .status("PENDING")
                .amount(new BigDecimal("1500000"))
                .transactionDate(todayDt)
                .build();
        Transaction refundCovered = Transaction.builder()
                .transactionId(refundWithActiveVoucherId)
                .transactionCode("HT-02")
                .transactionType("EXPENSE")
                .category("CUSTOMER_REFUND")
                .status("PENDING")
                .amount(new BigDecimal("2000000"))
                .transactionDate(todayDt)
                .build();

        when(transactionRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(verifiedReceiptToday));
        when(transactionRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(pendingTransfer, refundOpen, refundCovered));

        when(paymentInvoiceAllocationRepository.findByTransactionIdInAndAllocationStatus(
                anyCollection(), eq(PaymentAllocationStatus.ACTIVE)))
                .thenReturn(List.of(PaymentInvoiceAllocation.builder()
                        .transactionId(verifiedReceiptToday.getTransactionId())
                        .allocatedAmount(new BigDecimal("4000000"))
                        .allocationStatus(PaymentAllocationStatus.ACTIVE)
                        .build()));
        when(paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(anyCollection()))
                .thenReturn(List.of());

        PaymentVoucher paidExpenseToday = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("PC-01")
                .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                .status(PaymentVoucherStatus.PAID)
                .voucherDate(today)
                .amount(new BigDecimal("4000000"))
                .build();
        PaymentVoucher paidTransferToday = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("CKNB-01")
                .voucherCategory(PaymentVoucherCategory.INTERNAL_TRANSFER)
                .status(PaymentVoucherStatus.PAID)
                .voucherDate(today)
                .amount(new BigDecimal("2000000"))
                .build();

        PaymentVoucher pendingOwnerVoucher = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("PC-02")
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .status(PaymentVoucherStatus.PENDING_APPROVAL)
                .requiresOwnerApproval(true)
                .amount(new BigDecimal("25000000"))
                .build();
        PaymentVoucher pendingStaffVoucher = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("PC-03")
                .voucherCategory(PaymentVoucherCategory.PETTY_CASH)
                .status(PaymentVoucherStatus.PENDING_APPROVAL)
                .requiresOwnerApproval(false)
                .amount(new BigDecimal("2000000"))
                .build();
        PaymentVoucher activeRefundVoucher = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("PC-04")
                .linkedRefundTransactionId(refundWithActiveVoucherId)
                .status(PaymentVoucherStatus.APPROVED)
                .amount(new BigDecimal("2000000"))
                .build();

        when(paymentVoucherRepository.findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
                PaymentVoucherStatus.PAID, today, today))
                .thenReturn(List.of(paidExpenseToday, paidTransferToday));
        when(paymentVoucherRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(pendingOwnerVoucher, pendingStaffVoucher));
        when(paymentVoucherRepository.findByLinkedRefundTransactionIdIn(anyCollection()))
                .thenReturn(List.of(activeRefundVoucher));

        when(salesInvoiceRepository.countPendingElectronicLink()).thenReturn(2L);
        when(eInvoiceIntegrationLogRepository.countByStatus("FAILED")).thenReturn(1L);

        AccountingDashboardOverviewResponse res = service.getOverview(from, today, null, null);

        assertEquals(new BigDecimal("15000000"), res.totalCashBalance());
        assertEquals(new BigDecimal("53000000"), res.totalBankBalance());
        assertEquals(new BigDecimal("68000000"), res.totalLiquidAssets());
        assertEquals(1L, res.lowBalanceAccountCount());

        assertEquals(new BigDecimal("40000000"), res.totalReceivablesAr());
        assertEquals(new BigDecimal("12000000"), res.overdueReceivablesAr());
        assertEquals(new BigDecimal("25000000"), res.totalPayablesAp());
        assertEquals(new BigDecimal("8000000"), res.overduePayablesAp());
        assertEquals(new BigDecimal("5000000"), res.dueSoonPayablesAp());

        assertEquals(new BigDecimal("100000000"), res.periodGrossRevenue());
        assertEquals(new BigDecimal("95000000"), res.periodNetRevenue());
        assertEquals(new BigDecimal("20000000"), res.periodOperatingExpense());
        assertEquals(new BigDecimal("30000000"), res.periodProvisionalProfit());

        assertEquals(new BigDecimal("10000000"), res.todayCashIn());
        assertEquals(new BigDecimal("4000000"), res.todayCashOut());
        assertEquals(new BigDecimal("6000000"), res.todayNetCashflow());

        assertEquals(1L, res.unreconciledBankTransferCount());
        assertEquals(1L, res.unallocatedReceiptCount());
        assertEquals(2L, res.pendingVoucherApprovalCount());
        assertEquals(1L, res.mismatchedSupplierInvoiceCount());
        assertEquals(1L, res.pendingRefundCount());

        Map<String, SmartAccountingAlertItem> alertsByCode = res.alerts().stream()
                .collect(Collectors.toMap(SmartAccountingAlertItem::alertCode, Function.identity()));
        assertTrue(alertsByCode.containsKey("LOW_CASH_BALANCE"));
        assertTrue(alertsByCode.containsKey("OVERDUE_AP"));
        assertTrue(alertsByCode.containsKey("THREE_WAY_MISMATCH"));
        assertTrue(alertsByCode.containsKey("OWNER_APPROVAL_VOUCHERS"));
        assertTrue(alertsByCode.containsKey("PENDING_CUSTOMER_REFUND"));
        assertTrue(alertsByCode.containsKey("DUE_SOON_AP"));
        assertTrue(alertsByCode.containsKey("OVERDUE_AR"));
        assertTrue(alertsByCode.containsKey("UNRECONCILED_BANK_TRANSFER"));
        assertTrue(alertsByCode.containsKey("UNALLOCATED_RECEIPTS"));
        assertTrue(alertsByCode.containsKey("EINVOICE_ATTENTION"));
        assertEquals("/app/accounts-payable", alertsByCode.get("THREE_WAY_MISMATCH").targetRoute());
    }

    @Test
    void getOverview_invalidDateRange_throwsAppException() {
        LocalDate from = LocalDate.of(2026, 5, 10);
        LocalDate to = LocalDate.of(2026, 5, 1);

        AppException ex = assertThrows(AppException.class, () -> service.getOverview(from, to, null, null));
        assertEquals(FinancialReportErrorCode.INVALID_DATE_RANGE, ex.getErrorCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getCashflow_groupsByMonthAndExcludesInternalTransfersWhenUnfiltered() {
        LocalDate from = LocalDate.of(2026, 3, 1);
        LocalDate to = LocalDate.of(2026, 4, 30);

        Transaction marchReceipt = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionType("RECEIPT")
                .status("VERIFIED")
                .paymentMethod("CASH")
                .amount(new BigDecimal("12000000"))
                .approvedAt(LocalDate.of(2026, 3, 15).atTime(9, 0).atZone(VN_ZONE).toOffsetDateTime())
                .build();
        Transaction aprilReceipt = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionType("RECEIPT")
                .status("VERIFIED")
                .paymentMethod("BANK_TRANSFER")
                .amount(new BigDecimal("20000000"))
                .transactionDate(LocalDate.of(2026, 4, 5).atTime(14, 0).atZone(VN_ZONE).toOffsetDateTime())
                .build();
        when(transactionRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(marchReceipt, aprilReceipt));

        PaymentVoucher marchExpense = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                .status(PaymentVoucherStatus.PAID)
                .voucherDate(LocalDate.of(2026, 3, 20))
                .amount(new BigDecimal("5000000"))
                .build();
        PaymentVoucher aprilInternalTransfer = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCategory(PaymentVoucherCategory.INTERNAL_TRANSFER)
                .status(PaymentVoucherStatus.PAID)
                .voucherDate(LocalDate.of(2026, 4, 10))
                .amount(new BigDecimal("9000000"))
                .build();
        when(paymentVoucherRepository.findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
                PaymentVoucherStatus.PAID, from, to))
                .thenReturn(List.of(marchExpense, aprilInternalTransfer));

        AccountingCashflowResponse res = service.getCashflow("MONTH", from, to, null);

        assertEquals("MONTH", res.granularity());
        assertEquals(new BigDecimal("32000000"), res.totalInflow());
        assertEquals(new BigDecimal("5000000"), res.totalOutflow());
        assertEquals(new BigDecimal("27000000"), res.netCashflow());
        assertEquals(2, res.points().size());

        AccountingCashflowPointResponse march = res.points().get(0);
        assertEquals("2026-03", march.periodKey());
        assertEquals(new BigDecimal("12000000"), march.inflow());
        assertEquals(new BigDecimal("5000000"), march.outflow());
        assertEquals(new BigDecimal("7000000"), march.netFlow());

        AccountingCashflowPointResponse april = res.points().get(1);
        assertEquals("2026-04", april.periodKey());
        assertEquals(new BigDecimal("20000000"), april.inflow());
        assertEquals(BigDecimal.ZERO, april.outflow());
        assertEquals(new BigDecimal("20000000"), april.netFlow());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getCashflow_withSpecificBankAccount_includesIncomingInternalTransferAndFiltersPaymentMethod() {
        UUID bankId = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 4, 12);

        CashAccount bankAccount = CashAccount.builder()
                .cashAccountId(bankId)
                .accountType(CashAccountType.BANK)
                .isDefault(true)
                .status(CashAccountStatus.ACTIVE)
                .build();
        when(cashAccountRepository.findById(bankId)).thenReturn(Optional.of(bankAccount));

        Transaction bankReceipt = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionType("RECEIPT")
                .status("VERIFIED")
                .paymentMethod("BANK_TRANSFER")
                .amount(new BigDecimal("18000000"))
                .approvedAt(day.atTime(11, 0).atZone(VN_ZONE).toOffsetDateTime())
                .build();
        Transaction cashReceipt = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionType("RECEIPT")
                .status("VERIFIED")
                .paymentMethod("CASH")
                .amount(new BigDecimal("3000000"))
                .approvedAt(day.atTime(12, 0).atZone(VN_ZONE).toOffsetDateTime())
                .build();
        when(transactionRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(bankReceipt, cashReceipt));

        PaymentVoucher outgoing = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .cashAccountId(bankId)
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .status(PaymentVoucherStatus.PAID)
                .voucherDate(day)
                .amount(new BigDecimal("7000000"))
                .build();
        PaymentVoucher incomingTransfer = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .cashAccountId(UUID.randomUUID())
                .targetCashAccountId(bankId)
                .voucherCategory(PaymentVoucherCategory.INTERNAL_TRANSFER)
                .status(PaymentVoucherStatus.PAID)
                .voucherDate(day)
                .amount(new BigDecimal("5000000"))
                .build();
        when(paymentVoucherRepository.findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
                PaymentVoucherStatus.PAID, day, day))
                .thenReturn(List.of(outgoing, incomingTransfer));

        AccountingCashflowResponse res = service.getCashflow("DAY", day, day, bankId);

        assertEquals(new BigDecimal("23000000"), res.totalInflow());
        assertEquals(new BigDecimal("7000000"), res.totalOutflow());
        assertEquals(new BigDecimal("16000000"), res.netCashflow());
        assertEquals(1, res.points().size());
    }

    @Test
    void getCashflow_invalidGranularity_throwsAppException() {
        AppException ex = assertThrows(AppException.class,
                () -> service.getCashflow("HOURLY", null, null, null));
        assertEquals(CommonErrorCode.INVALID_REQUEST_PARAM, ex.getErrorCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getTaskCenter_buildsAllSevenBucketsWithExactRoutesAndPriorities() {
        LocalDate today = LocalDate.now(VN_ZONE);
        OffsetDateTime nowDt = OffsetDateTime.now(VN_ZONE);
        UUID supplierId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        // 1 & 2: Pending approval (<=20M and >20M) + Approved awaiting pay
        PaymentVoucher pendingSmall = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("DNTT-01")
                .voucherCategory(PaymentVoucherCategory.PETTY_CASH)
                .payeeType(PayeeType.STAFF)
                .paymentMethod(VoucherPaymentMethod.CASH)
                .recipientName("Nguyễn Văn A")
                .reason("Mua văn phòng phẩm")
                .voucherDate(today)
                .amount(new BigDecimal("1500000"))
                .status(PaymentVoucherStatus.PENDING_APPROVAL)
                .requiresOwnerApproval(false)
                .createdAt(nowDt)
                .build();
        PaymentVoucher pendingLarge = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("DNTT-02")
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER)
                .supplierId(supplierId)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .recipientName("NCC Bơm Nước")
                .reason("Thanh toán lô hàng bơm")
                .voucherDate(today)
                .amount(new BigDecimal("35000000"))
                .status(PaymentVoucherStatus.PENDING_APPROVAL)
                .requiresOwnerApproval(true)
                .createdAt(nowDt)
                .build();
        PaymentVoucher approvedWaitPay = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode("DNTT-03")
                .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                .payeeType(PayeeType.OTHER)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .recipientName("Điện lực HN")
                .reason("Tiền điện tháng")
                .voucherDate(today)
                .amount(new BigDecimal("4200000"))
                .status(PaymentVoucherStatus.APPROVED)
                .createdAt(nowDt)
                .build();

        when(paymentVoucherRepository.findAll(any(Specification.class))).thenAnswer(inv -> {
            // Return both pending and approved; service filters by exact status
            return List.of(pendingSmall, pendingLarge, approvedWaitPay);
        });

        // 3 & 6: Pending refund + Pending bank transfer
        Transaction pendingRefund = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionCode("HT-001")
                .transactionType("EXPENSE")
                .category("CUSTOMER_REFUND")
                .status("PENDING")
                .customerId(customerId)
                .orderId(orderId)
                .amount(new BigDecimal("2500000"))
                .transactionDate(nowDt)
                .build();
        Transaction pendingBankTransfer = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionCode("CK-001")
                .transactionType("RECEIPT")
                .paymentMethod("BANK_TRANSFER")
                .status("PENDING")
                .customerId(customerId)
                .orderId(orderId)
                .referenceNo("FT260001")
                .amount(new BigDecimal("8000000"))
                .transactionDate(nowDt)
                .build();
        // 7a: Verified receipt with remaining unallocated amount
        Transaction verifiedReceipt = Transaction.builder()
                .transactionId(UUID.randomUUID())
                .transactionCode("PT-001")
                .transactionType("RECEIPT")
                .paymentMethod("CASH")
                .status("VERIFIED")
                .customerId(customerId)
                .orderId(orderId)
                .amount(new BigDecimal("9000000"))
                .transactionDate(nowDt)
                .build();

        when(transactionRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(pendingRefund, pendingBankTransfer));
        when(transactionRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(verifiedReceipt));
        when(paymentVoucherRepository.findByLinkedRefundTransactionIdIn(anyCollection()))
                .thenReturn(List.of());
        when(paymentInvoiceAllocationRepository.findByTransactionIdInAndAllocationStatus(
                anyCollection(), eq(PaymentAllocationStatus.ACTIVE)))
                .thenReturn(List.of());
        when(paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(anyCollection()))
                .thenReturn(List.of());

        // 4 & 5: Mismatched invoice + Overdue AP invoice
        SupplierInvoice mismatchedInv = SupplierInvoice.builder()
                .supplierInvoiceId(UUID.randomUUID())
                .systemInvoiceCode("HDNCC-10")
                .supplierInvoiceNo("00010")
                .supplierId(supplierId)
                .totalAmount(new BigDecimal("12000000"))
                .paidAmount(BigDecimal.ZERO)
                .dueDate(today.minusDays(2))
                .matchingStatus(ThreeWayMatchStatus.MISMATCHED)
                .discrepancyApproved(false)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .createdAt(nowDt)
                .build();
        when(supplierInvoiceRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(mismatchedInv));
        when(supplierInvoiceRepository.findByStatusAndPaymentStatusNotOrderByDueDateAscInvoiceDateAsc(
                SupplierInvoiceStatus.CONFIRMED, SupplierInvoicePaymentStatus.PAID))
                .thenReturn(List.of(mismatchedInv));

        // 7b: Issued SalesInvoice without providerInvoiceId
        SalesInvoice pendingEInvoice = SalesInvoice.builder()
                .invoiceId(UUID.randomUUID())
                .invoiceCode("INV-2026-001")
                .orderId(orderId)
                .customerId(customerId)
                .status("ISSUED")
                .totalAmount(new BigDecimal("6000000"))
                .issueDate(nowDt)
                .build();
        when(salesInvoiceRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(pendingEInvoice));

        lenient().when(supplierRepository.findAllById(anyCollection())).thenReturn(List.of(
                Supplier.builder().supplierId(supplierId).supplierName("NCC Bơm Nước").build()));
        lenient().when(customerRepository.findAllById(anyCollection())).thenReturn(List.of(
                Customer.builder().customerId(customerId).customerName("Công ty Thủy Sản X").build()));
        lenient().when(orderRepository.findAllById(anyCollection())).thenReturn(List.of(
                Order.builder().orderId(orderId).orderCode("ORD-001").build()));

        AccountingTaskCenterResponse res = service.getTaskCenter();

        assertNotNull(res.generatedAt());
        assertEquals(7, res.buckets().size());
        assertEquals(9L, res.totalPendingTasks());
        // High priority items: pendingLarge (1) + pendingRefund (1) + mismatchedInv (1) + overdueInv (1) + pendingBankTransfer (1) = 5
        assertEquals(5L, res.highPriorityCount());

        Map<String, AccountingTaskBucketResponse> bucketsByCode = res.buckets().stream()
                .collect(Collectors.toMap(AccountingTaskBucketResponse::bucketCode, Function.identity()));

        assertEquals(2L, bucketsByCode.get("PENDING_VOUCHER_APPROVAL").totalCount());
        assertTrue(bucketsByCode.get("PENDING_VOUCHER_APPROVAL").items().stream()
                .anyMatch(item -> item.requiresOwnerAction() && "DNTT-02".equals(item.documentCode())));
        assertFalse(bucketsByCode.get("PENDING_VOUCHER_APPROVAL").items().stream()
                .filter(item -> "DNTT-01".equals(item.documentCode()))
                .findFirst().orElseThrow().requiresOwnerAction());

        assertEquals(1L, bucketsByCode.get("APPROVED_VOUCHER_AWAITING_PAY").totalCount());
        assertEquals(1L, bucketsByCode.get("CUSTOMER_REFUND_PENDING").totalCount());
        assertEquals(1L, bucketsByCode.get("THREE_WAY_MISMATCH").totalCount());
        assertEquals(1L, bucketsByCode.get("AP_DUE_OR_OVERDUE").totalCount());
        assertEquals(1L, bucketsByCode.get("BANK_TRANSFER_VERIFICATION").totalCount());
        assertEquals(2L, bucketsByCode.get("UNALLOCATED_RECEIPTS_AND_EINVOICE").totalCount());

        assertEquals("/app/payment-vouchers", bucketsByCode.get("PENDING_VOUCHER_APPROVAL").targetRoute());
        assertEquals("/app/accounts-payable", bucketsByCode.get("THREE_WAY_MISMATCH").targetRoute());
        assertEquals("/app/payment-verifications", bucketsByCode.get("BANK_TRANSFER_VERIFICATION").targetRoute());
    }
}
