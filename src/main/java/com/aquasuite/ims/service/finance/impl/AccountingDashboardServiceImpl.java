package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.dto.finance.response.AccountingCashflowPointResponse;
import com.aquasuite.ims.dto.finance.response.AccountingCashflowResponse;
import com.aquasuite.ims.dto.finance.response.AccountingDashboardOverviewResponse;
import com.aquasuite.ims.dto.finance.response.AccountingTaskBucketResponse;
import com.aquasuite.ims.dto.finance.response.AccountingTaskCenterResponse;
import com.aquasuite.ims.dto.finance.response.AccountingTaskItemResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingPartnerRowResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingReportResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.SmartAccountingAlertItem;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.entity.finance.PaymentInvoiceAllocation;
import com.aquasuite.ims.entity.finance.PaymentReceiptRefundSettlement;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.aquasuite.ims.enums.finance.PaymentAllocationStatus;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.finance.FinancialReportErrorCode;
import com.aquasuite.ims.exception.finance.PaymentVoucherErrorCode;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.repository.finance.CashAccountRepository;
import com.aquasuite.ims.repository.finance.PaymentInvoiceAllocationRepository;
import com.aquasuite.ims.repository.finance.PaymentReceiptRefundSettlementRepository;
import com.aquasuite.ims.repository.finance.PaymentVoucherRepository;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import com.aquasuite.ims.repository.sales.EInvoiceIntegrationLogRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.service.finance.AccountingDashboardService;
import com.aquasuite.ims.service.finance.FinancialReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AccountingDashboardServiceImpl implements AccountingDashboardService {

    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal OWNER_APPROVAL_THRESHOLD = new BigDecimal("20000000");
    private static final int MAX_BUCKET_ITEMS = 50;
    private static final int MAX_PREPOPULATED_BUCKETS = 120;
    private static final DateTimeFormatter VN_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<String> VALID_GRANULARITIES = Set.of("DAY", "WEEK", "MONTH", "QUARTER", "YEAR");
    private static final List<PaymentVoucherStatus> INACTIVE_VOUCHER_STATUSES = List.of(
            PaymentVoucherStatus.REJECTED, PaymentVoucherStatus.CANCELLED, PaymentVoucherStatus.VOIDED);

    private final CashAccountRepository cashAccountRepository;
    private final PaymentVoucherRepository paymentVoucherRepository;
    private final TransactionRepository transactionRepository;
    private final PaymentInvoiceAllocationRepository paymentInvoiceAllocationRepository;
    private final PaymentReceiptRefundSettlementRepository paymentReceiptRefundSettlementRepository;
    private final SalesInvoiceRepository salesInvoiceRepository;
    private final EInvoiceIntegrationLogRepository eInvoiceIntegrationLogRepository;
    private final CustomerRepository customerRepository;
    private final OrderRepository orderRepository;
    private final FinancialReportService financialReportService;

    @Override
    @Transactional(readOnly = true)
    public AccountingDashboardOverviewResponse getOverview(
            LocalDate from,
            LocalDate to,
            UUID cashAccountId,
            UUID supplierId) {
        LocalDate today = LocalDate.now(VIETNAM_ZONE);
        LocalDate effectiveTo = to != null ? to : today;
        LocalDate effectiveFrom = from != null ? from : effectiveTo.withDayOfMonth(1);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new AppException(FinancialReportErrorCode.INVALID_DATE_RANGE);
        }

        CashAccount selectedAccount = null;
        List<CashAccount> accounts;
        if (cashAccountId != null) {
            selectedAccount = cashAccountRepository.findById(cashAccountId)
                    .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
            accounts = List.of(selectedAccount);
        } else {
            accounts = safeList(cashAccountRepository
                    .findByStatusOrderByAccountTypeAscIsDefaultDescAccountCodeAsc(CashAccountStatus.ACTIVE));
        }

        BigDecimal totalCashBalance = ZERO;
        BigDecimal totalBankBalance = ZERO;
        long lowBalanceAccountCount = 0;
        BigDecimal lowBalanceAmount = ZERO;

        for (CashAccount account : accounts) {
            BigDecimal bal = amount(account.getCurrentBalance());
            if (account.getAccountType() == CashAccountType.CASH) {
                totalCashBalance = totalCashBalance.add(bal);
            } else if (account.getAccountType() == CashAccountType.BANK) {
                totalBankBalance = totalBankBalance.add(bal);
            }
            if (account.getStatus() == CashAccountStatus.ACTIVE
                    && bal.compareTo(amount(account.getMinAlertBalance())) <= 0) {
                lowBalanceAccountCount++;
                lowBalanceAmount = lowBalanceAmount.add(bal);
            }
        }
        BigDecimal totalLiquidAssets = totalCashBalance.add(totalBankBalance);

        // Reuse FinancialReportService so AR and P&L match Reports 100%
        DebtAgingReportResponse arAging = financialReportService.getDebtAgingReport("AR", today);
        BigDecimal totalReceivablesAr = arAging != null ? amount(arAging.grandTotalRemaining()) : ZERO;
        BigDecimal overdueReceivablesAr = sumOverdueFromAging(arAging);

        PnlReportResponse pnl = financialReportService.getPnlReport(effectiveFrom, effectiveTo);
        BigDecimal periodGrossRevenue = pnl != null ? amount(pnl.grossRevenue()) : ZERO;
        BigDecimal periodNetRevenue = pnl != null ? amount(pnl.netRevenue()) : ZERO;
        BigDecimal periodOperatingExpense = pnl != null ? amount(pnl.operatingExpenses()) : ZERO;
        BigDecimal periodProvisionalProfit = pnl != null ? amount(pnl.operatingProfit()) : ZERO;

        CashflowTotals todayTotals = computeTodayCashflow(today, selectedAccount);
        BigDecimal todayCashIn = todayTotals.inflow();
        BigDecimal todayCashOut = todayTotals.outflow();
        BigDecimal todayNetCashflow = todayCashIn.subtract(todayCashOut);

        List<Transaction> pendingBankTransfers = loadPendingBankTransfers();
        long unreconciledBankTransferCount = pendingBankTransfers.size();
        BigDecimal unreconciledBankTransferAmount = sumTransactions(pendingBankTransfers);

        List<ReceiptWithRemaining> unallocatedReceipts = loadUnallocatedVerifiedReceipts();
        long unallocatedReceiptCount = unallocatedReceipts.size();
        BigDecimal unallocatedReceiptAmount = unallocatedReceipts.stream()
                .map(ReceiptWithRemaining::remainingAmount)
                .reduce(ZERO, BigDecimal::add);

        List<PaymentVoucher> pendingVouchers = loadVouchersByStatus(PaymentVoucherStatus.PENDING_APPROVAL).stream()
                .filter(v -> supplierId == null || supplierId.equals(v.getSupplierId()))
                .toList();
        long pendingVoucherApprovalCount = pendingVouchers.size();
        long ownerVoucherCount = pendingVouchers.stream()
                .filter(this::requiresOwnerApproval)
                .count();
        BigDecimal pendingVoucherAmount = sumVouchers(pendingVouchers);
        BigDecimal ownerVoucherAmount = pendingVouchers.stream()
                .filter(this::requiresOwnerApproval)
                .map(v -> amount(v.getAmount()))
                .reduce(ZERO, BigDecimal::add);

        List<Transaction> pendingRefunds = loadPendingRefundCandidates();
        long pendingRefundCount = pendingRefunds.size();
        BigDecimal pendingRefundAmount = sumTransactions(pendingRefunds);

        long pendingEInvoiceCount = salesInvoiceRepository.countPendingElectronicLink();
        long failedEInvoiceLogCount = eInvoiceIntegrationLogRepository.countByStatus("FAILED");

        List<SmartAccountingAlertItem> alerts = buildSmartAlerts(
                lowBalanceAccountCount, lowBalanceAmount,
                ownerVoucherCount, ownerVoucherAmount,
                pendingVoucherApprovalCount, pendingVoucherAmount,
                pendingRefundCount, pendingRefundAmount,
                arAging, overdueReceivablesAr,
                unreconciledBankTransferCount, unreconciledBankTransferAmount,
                unallocatedReceiptCount, unallocatedReceiptAmount,
                pendingEInvoiceCount, failedEInvoiceLogCount);

        return AccountingDashboardOverviewResponse.builder()
                .fromDate(effectiveFrom)
                .toDate(effectiveTo)
                .totalCashBalance(totalCashBalance)
                .totalBankBalance(totalBankBalance)
                .totalLiquidAssets(totalLiquidAssets)
                .lowBalanceAccountCount(lowBalanceAccountCount)
                .totalReceivablesAr(totalReceivablesAr)
                .overdueReceivablesAr(overdueReceivablesAr)
                .periodGrossRevenue(periodGrossRevenue)
                .periodNetRevenue(periodNetRevenue)
                .periodOperatingExpense(periodOperatingExpense)
                .periodProvisionalProfit(periodProvisionalProfit)
                .todayCashIn(todayCashIn)
                .todayCashOut(todayCashOut)
                .todayNetCashflow(todayNetCashflow)
                .unreconciledBankTransferCount(unreconciledBankTransferCount)
                .unallocatedReceiptCount(unallocatedReceiptCount)
                .pendingVoucherApprovalCount(pendingVoucherApprovalCount)
                .pendingRefundCount(pendingRefundCount)
                .alerts(alerts)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AccountingCashflowResponse getCashflow(
            String granularity,
            LocalDate from,
            LocalDate to,
            UUID cashAccountId) {
        String resolvedGranularity = (granularity == null || granularity.isBlank())
                ? "DAY"
                : granularity.trim().toUpperCase(Locale.ROOT);
        if (!VALID_GRANULARITIES.contains(resolvedGranularity)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Chu kỳ dòng tiền không hợp lệ (hỗ trợ DAY, WEEK, MONTH, QUARTER, YEAR): " + granularity);
        }

        LocalDate today = LocalDate.now(VIETNAM_ZONE);
        LocalDate effectiveTo = to != null ? to : today;
        LocalDate effectiveFrom = from != null ? from : defaultCashflowFrom(resolvedGranularity, effectiveTo);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new AppException(FinancialReportErrorCode.INVALID_DATE_RANGE);
        }

        CashAccount selectedAccount = null;
        boolean includeReceiptsForAccount = true;
        String expectedMethod = null;
        if (cashAccountId != null) {
            selectedAccount = cashAccountRepository.findById(cashAccountId)
                    .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
            expectedMethod = selectedAccount.getAccountType() == CashAccountType.CASH ? "CASH" : "BANK_TRANSFER";
            includeReceiptsForAccount = Boolean.TRUE.equals(selectedAccount.getIsDefault())
                    || cashAccountRepository.findFirstByAccountTypeAndIsDefaultTrueAndStatus(
                            selectedAccount.getAccountType(), CashAccountStatus.ACTIVE).isEmpty();
        }

        Map<String, CashflowAccumulator> buckets = new TreeMap<>();
        prepopulateBucketsIfBounded(buckets, resolvedGranularity, effectiveFrom, effectiveTo);

        BigDecimal totalInflow = ZERO;
        BigDecimal totalOutflow = ZERO;

        if (includeReceiptsForAccount) {
            List<Transaction> verifiedReceipts = loadVerifiedReceipts();
            for (Transaction receipt : verifiedReceipts) {
                BigDecimal amt = amount(receipt.getAmount());
                if (amt.compareTo(ZERO) <= 0) {
                    continue;
                }
                if (expectedMethod != null && !expectedMethod.equalsIgnoreCase(receipt.getPaymentMethod())) {
                    continue;
                }
                LocalDate entryDate = postingDateOf(receipt);
                if (entryDate == null || entryDate.isBefore(effectiveFrom) || entryDate.isAfter(effectiveTo)) {
                    continue;
                }
                PeriodKeyLabel kl = resolvePeriodKeyLabel(entryDate, resolvedGranularity);
                buckets.computeIfAbsent(kl.key(), k -> new CashflowAccumulator(kl.key(), kl.label()))
                        .addInflow(amt);
                totalInflow = totalInflow.add(amt);
            }
        }

        List<PaymentVoucher> paidVouchers = safeList(paymentVoucherRepository
                .findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
                        PaymentVoucherStatus.PAID, effectiveFrom, effectiveTo));
        for (PaymentVoucher voucher : paidVouchers) {
            if (voucher.getStatus() != PaymentVoucherStatus.PAID || voucher.getVoucherDate() == null) {
                continue;
            }
            if (voucher.getVoucherDate().isBefore(effectiveFrom) || voucher.getVoucherDate().isAfter(effectiveTo)) {
                continue;
            }
            BigDecimal amt = amount(voucher.getAmount());
            if (amt.compareTo(ZERO) <= 0) {
                continue;
            }

            if (cashAccountId == null) {
                if (voucher.getVoucherCategory() == PaymentVoucherCategory.INTERNAL_TRANSFER) {
                    continue;
                }
                PeriodKeyLabel kl = resolvePeriodKeyLabel(voucher.getVoucherDate(), resolvedGranularity);
                buckets.computeIfAbsent(kl.key(), k -> new CashflowAccumulator(kl.key(), kl.label()))
                        .addOutflow(amt);
                totalOutflow = totalOutflow.add(amt);
            } else {
                if (cashAccountId.equals(voucher.getCashAccountId())) {
                    PeriodKeyLabel kl = resolvePeriodKeyLabel(voucher.getVoucherDate(), resolvedGranularity);
                    buckets.computeIfAbsent(kl.key(), k -> new CashflowAccumulator(kl.key(), kl.label()))
                            .addOutflow(amt);
                    totalOutflow = totalOutflow.add(amt);
                }
                if (voucher.getVoucherCategory() == PaymentVoucherCategory.INTERNAL_TRANSFER
                        && cashAccountId.equals(voucher.getTargetCashAccountId())) {
                    PeriodKeyLabel kl = resolvePeriodKeyLabel(voucher.getVoucherDate(), resolvedGranularity);
                    buckets.computeIfAbsent(kl.key(), k -> new CashflowAccumulator(kl.key(), kl.label()))
                            .addInflow(amt);
                    totalInflow = totalInflow.add(amt);
                }
            }
        }

        List<AccountingCashflowPointResponse> points = buckets.values().stream()
                .map(CashflowAccumulator::toResponse)
                .toList();

        return AccountingCashflowResponse.builder()
                .granularity(resolvedGranularity)
                .fromDate(effectiveFrom)
                .toDate(effectiveTo)
                .cashAccountId(cashAccountId)
                .totalInflow(totalInflow)
                .totalOutflow(totalOutflow)
                .netCashflow(totalInflow.subtract(totalOutflow))
                .points(points)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AccountingTaskCenterResponse getTaskCenter() {
        LocalDate today = LocalDate.now(VIETNAM_ZONE);

        // 1. PENDING_VOUCHER_APPROVAL
        List<PaymentVoucher> pendingVouchers = loadVouchersByStatus(PaymentVoucherStatus.PENDING_APPROVAL).stream()
                .sorted(Comparator.comparing(PaymentVoucher::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        // 2. APPROVED_VOUCHER_AWAITING_PAY
        List<PaymentVoucher> approvedVouchers = loadVouchersByStatus(PaymentVoucherStatus.APPROVED).stream()
                .sorted(Comparator.comparing(PaymentVoucher::getVoucherDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PaymentVoucher::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        // 3. CUSTOMER_REFUND_PENDING
        List<Transaction> pendingRefunds = loadPendingRefundCandidates();

        // 4. BANK_TRANSFER_VERIFICATION
        List<Transaction> pendingBankTransfers = loadPendingBankTransfers();

        // 5. UNALLOCATED_RECEIPTS_AND_EINVOICE
        List<ReceiptWithRemaining> unallocatedReceipts = loadUnallocatedVerifiedReceipts();
        List<SalesInvoice> pendingEInvoices = loadPendingElectronicInvoices();

        // Batch-load lookup maps
        Set<UUID> customerIds = new HashSet<>();
        pendingRefunds.stream().map(Transaction::getCustomerId).filter(Objects::nonNull).forEach(customerIds::add);
        pendingBankTransfers.stream().map(Transaction::getCustomerId).filter(Objects::nonNull).forEach(customerIds::add);
        unallocatedReceipts.stream().map(r -> r.transaction().getCustomerId()).filter(Objects::nonNull).forEach(customerIds::add);
        pendingEInvoices.stream().map(SalesInvoice::getCustomerId).filter(Objects::nonNull).forEach(customerIds::add);
        Map<UUID, Customer> customersById = loadCustomersById(customerIds);

        Set<UUID> orderIds = new HashSet<>();
        pendingRefunds.stream().map(Transaction::getOrderId).filter(Objects::nonNull).forEach(orderIds::add);
        pendingBankTransfers.stream().map(Transaction::getOrderId).filter(Objects::nonNull).forEach(orderIds::add);
        unallocatedReceipts.stream().map(r -> r.transaction().getOrderId()).filter(Objects::nonNull).forEach(orderIds::add);
        pendingEInvoices.stream().map(SalesInvoice::getOrderId).filter(Objects::nonNull).forEach(orderIds::add);
        Map<UUID, Order> ordersById = loadOrdersById(orderIds);

        List<AccountingTaskBucketResponse> buckets = new ArrayList<>();

        // Bucket 1: PENDING_VOUCHER_APPROVAL
        buckets.add(buildPendingVoucherBucket(pendingVouchers));

        // Bucket 2: APPROVED_VOUCHER_AWAITING_PAY
        buckets.add(buildApprovedVoucherBucket(approvedVouchers));

        // Bucket 3: CUSTOMER_REFUND_PENDING
        buckets.add(buildRefundBucket(pendingRefunds, customersById, ordersById));

        // Bucket 4: BANK_TRANSFER_VERIFICATION
        buckets.add(buildBankTransferBucket(pendingBankTransfers, customersById, ordersById));

        // Bucket 5: UNALLOCATED_RECEIPTS_AND_EINVOICE
        buckets.add(buildUnallocatedAndEInvoiceBucket(unallocatedReceipts, pendingEInvoices, customersById, ordersById));

        long totalPendingTasks = buckets.stream().mapToLong(AccountingTaskBucketResponse::totalCount).sum();
        BigDecimal totalActionableAmount = buckets.stream()
                .map(AccountingTaskBucketResponse::totalAmount)
                .filter(Objects::nonNull)
                .reduce(ZERO, BigDecimal::add);

        long highPriorityCount = countHighPriorityTasks(
                pendingVouchers,
                pendingRefunds,
                pendingBankTransfers);

        return AccountingTaskCenterResponse.builder()
                .generatedAt(OffsetDateTime.now(VIETNAM_ZONE))
                .totalPendingTasks(totalPendingTasks)
                .highPriorityCount(highPriorityCount)
                .totalActionableAmount(totalActionableAmount)
                .buckets(buckets)
                .build();
    }

    // ── Task Center Bucket Builders ─────────────────────────────────────────

    private AccountingTaskBucketResponse buildPendingVoucherBucket(List<PaymentVoucher> vouchers) {
        String code = "PENDING_VOUCHER_APPROVAL";
        String route = "/app/payment-vouchers";
        boolean hasOwnerAction = vouchers.stream().anyMatch(this::requiresOwnerApproval);
        List<AccountingTaskItemResponse> items = vouchers.stream()
                .limit(MAX_BUCKET_ITEMS)
                .map(v -> {
                    boolean ownerNeeded = requiresOwnerApproval(v);
                    return AccountingTaskItemResponse.builder()
                            .bucketCode(code)
                            .itemId(v.getVoucherId())
                            .documentCode(v.getVoucherCode())
                            .title(v.getReason() != null && !v.getReason().isBlank()
                                    ? v.getReason()
                                    : "Phiếu chi chờ phê duyệt")
                            .subtitle(ownerNeeded
                                    ? "Vượt ngưỡng 20.000.000 đ — Bắt buộc Chủ cửa hàng duyệt"
                                    : "Trong hạn mức 20.000.000 đ — Kế toán hoặc Chủ cửa hàng duyệt")
                            .counterpartyName(v.getRecipientName())
                            .amount(amount(v.getAmount()))
                            .dueDate(v.getVoucherDate())
                            .createdAt(v.getCreatedAt())
                            .priority(ownerNeeded ? "HIGH" : "MEDIUM")
                            .statusLabel(ownerNeeded ? "Chờ Owner duyệt (> 20tr)" : "Chờ duyệt (<= 20tr)")
                            .requiresOwnerAction(ownerNeeded)
                            .targetRoute(route)
                            .build();
                })
                .toList();

        return AccountingTaskBucketResponse.builder()
                .bucketCode(code)
                .bucketTitle("Phiếu chi chờ phê duyệt")
                .description("Phiếu đề nghị thanh toán đang chờ duyệt (tách ngưỡng > 20tr cho Chủ cửa hàng)")
                .totalCount(vouchers.size())
                .totalAmount(sumVouchers(vouchers))
                .priority(hasOwnerAction ? "HIGH" : (vouchers.isEmpty() ? "LOW" : "MEDIUM"))
                .targetRoute(route)
                .items(items)
                .build();
    }

    private AccountingTaskBucketResponse buildApprovedVoucherBucket(List<PaymentVoucher> vouchers) {
        String code = "APPROVED_VOUCHER_AWAITING_PAY";
        String route = "/app/payment-vouchers";
        List<AccountingTaskItemResponse> items = vouchers.stream()
                .limit(MAX_BUCKET_ITEMS)
                .map(v -> AccountingTaskItemResponse.builder()
                        .bucketCode(code)
                        .itemId(v.getVoucherId())
                        .documentCode(v.getVoucherCode())
                        .title(v.getReason() != null && !v.getReason().isBlank()
                                ? v.getReason()
                                : "Phiếu chi đã duyệt chờ thực chi")
                        .subtitle("Đã được phê duyệt, chờ kế toán xác nhận chi tiền")
                        .counterpartyName(v.getRecipientName())
                        .amount(amount(v.getAmount()))
                        .dueDate(v.getVoucherDate())
                        .createdAt(v.getApprovedAt() != null ? v.getApprovedAt() : v.getCreatedAt())
                        .priority("MEDIUM")
                        .statusLabel("Đã duyệt · Chờ thực chi")
                        .requiresOwnerAction(false)
                        .targetRoute(route)
                        .build())
                .toList();

        return AccountingTaskBucketResponse.builder()
                .bucketCode(code)
                .bucketTitle("Phiếu chi đã duyệt chờ chi")
                .description("Phiếu chi đã được phê duyệt, chờ xác nhận thực chi và trừ số dư quỹ")
                .totalCount(vouchers.size())
                .totalAmount(sumVouchers(vouchers))
                .priority(vouchers.isEmpty() ? "LOW" : "MEDIUM")
                .targetRoute(route)
                .items(items)
                .build();
    }

    private AccountingTaskBucketResponse buildRefundBucket(
            List<Transaction> refunds,
            Map<UUID, Customer> customersById,
            Map<UUID, Order> ordersById) {
        String code = "CUSTOMER_REFUND_PENDING";
        String route = "/app/payment-vouchers";
        List<AccountingTaskItemResponse> items = refunds.stream()
                .limit(MAX_BUCKET_ITEMS)
                .map(tx -> {
                    Customer customer = tx.getCustomerId() != null ? customersById.get(tx.getCustomerId()) : null;
                    Order order = tx.getOrderId() != null ? ordersById.get(tx.getOrderId()) : null;
                    String customerName = customer != null ? customer.getCustomerName() : "Khách hàng";
                    String orderRef = order != null ? "Đơn " + order.getOrderCode() : "Giao dịch hoàn tiền";
                    return AccountingTaskItemResponse.builder()
                            .bucketCode(code)
                            .itemId(tx.getTransactionId())
                            .documentCode(tx.getTransactionCode())
                            .title("Hoàn tiền khách hàng · " + orderRef)
                            .subtitle(tx.getDescription() != null && !tx.getDescription().isBlank()
                                    ? tx.getDescription()
                                    : "Chưa lập phiếu chi hoàn tiền từ quỹ/ngân hàng")
                            .counterpartyName(customerName)
                            .amount(amount(tx.getAmount()))
                            .dueDate(postingDateOf(tx))
                            .createdAt(tx.getTransactionDate())
                            .priority("HIGH")
                            .statusLabel("Chờ lập phiếu chi hoàn tiền")
                            .requiresOwnerAction(false)
                            .targetRoute(route)
                            .build();
                })
                .toList();

        return AccountingTaskBucketResponse.builder()
                .bucketCode(code)
                .bucketTitle("Hoàn tiền khách hàng chờ chi")
                .description("Các yêu cầu hoàn tiền (CUSTOMER_REFUND/PENDING) chưa có phiếu chi đang hiệu lực")
                .totalCount(refunds.size())
                .totalAmount(sumTransactions(refunds))
                .priority(refunds.isEmpty() ? "LOW" : "HIGH")
                .targetRoute(route)
                .items(items)
                .build();
    }

    private AccountingTaskBucketResponse buildBankTransferBucket(
            List<Transaction> transfers,
            Map<UUID, Customer> customersById,
            Map<UUID, Order> ordersById) {
        String code = "BANK_TRANSFER_VERIFICATION";
        String route = "/app/payment-verifications";
        List<AccountingTaskItemResponse> items = transfers.stream()
                .limit(MAX_BUCKET_ITEMS)
                .map(tx -> {
                    Customer customer = tx.getCustomerId() != null ? customersById.get(tx.getCustomerId()) : null;
                    Order order = tx.getOrderId() != null ? ordersById.get(tx.getOrderId()) : null;
                    String customerName = customer != null ? customer.getCustomerName() : "Khách hàng";
                    String orderCode = order != null ? order.getOrderCode() : "—";
                    return AccountingTaskItemResponse.builder()
                            .bucketCode(code)
                            .itemId(tx.getTransactionId())
                            .documentCode(tx.getTransactionCode())
                            .title("Chuyển khoản đơn " + orderCode)
                            .subtitle(tx.getReferenceNo() != null && !tx.getReferenceNo().isBlank()
                                    ? "Mã tham chiếu: " + tx.getReferenceNo()
                                    : "Chờ kế toán đối chiếu sao kê ngân hàng")
                            .counterpartyName(customerName)
                            .amount(amount(tx.getAmount()))
                            .dueDate(postingDateOf(tx))
                            .createdAt(tx.getTransactionDate())
                            .priority("HIGH")
                            .statusLabel("Chuyển khoản chờ xác minh")
                            .requiresOwnerAction(false)
                            .targetRoute(route)
                            .build();
                })
                .toList();

        return AccountingTaskBucketResponse.builder()
                .bucketCode(code)
                .bucketTitle("Chuyển khoản khách chờ xác minh")
                .description("Khoản thanh toán chuyển khoản của khách hàng đang ở trạng thái PENDING")
                .totalCount(transfers.size())
                .totalAmount(sumTransactions(transfers))
                .priority(transfers.isEmpty() ? "LOW" : "HIGH")
                .targetRoute(route)
                .items(items)
                .build();
    }

    private AccountingTaskBucketResponse buildUnallocatedAndEInvoiceBucket(
            List<ReceiptWithRemaining> unallocatedReceipts,
            List<SalesInvoice> pendingEInvoices,
            Map<UUID, Customer> customersById,
            Map<UUID, Order> ordersById) {
        String code = "UNALLOCATED_RECEIPTS_AND_EINVOICE";
        String defaultRoute = "/app/payment-allocations";

        List<AccountingTaskItemResponse> combined = new ArrayList<>();
        for (ReceiptWithRemaining r : unallocatedReceipts) {
            Transaction tx = r.transaction();
            Customer customer = tx.getCustomerId() != null ? customersById.get(tx.getCustomerId()) : null;
            Order order = tx.getOrderId() != null ? ordersById.get(tx.getOrderId()) : null;
            String customerName = customer != null ? customer.getCustomerName() : "Khách hàng";
            combined.add(AccountingTaskItemResponse.builder()
                    .bucketCode(code)
                    .itemId(tx.getTransactionId())
                    .documentCode(tx.getTransactionCode())
                    .title("Phiếu thu chờ phân bổ · Đơn " + (order != null ? order.getOrderCode() : "—"))
                    .subtitle("Số tiền chưa phân bổ vào hóa đơn điện tử")
                    .counterpartyName(customerName)
                    .amount(r.remainingAmount())
                    .dueDate(postingDateOf(tx))
                    .createdAt(tx.getTransactionDate())
                    .priority("MEDIUM")
                    .statusLabel("Phiếu thu chờ phân bổ")
                    .requiresOwnerAction(false)
                    .targetRoute("/app/payment-allocations")
                    .build());
        }

        for (SalesInvoice inv : pendingEInvoices) {
            Customer customer = inv.getCustomerId() != null ? customersById.get(inv.getCustomerId()) : null;
            Order order = inv.getOrderId() != null ? ordersById.get(inv.getOrderId()) : null;
            String customerName = customer != null ? customer.getCustomerName() : "Khách hàng";
            combined.add(AccountingTaskItemResponse.builder()
                    .bucketCode(code)
                    .itemId(inv.getInvoiceId())
                    .documentCode(inv.getInvoiceCode())
                    .title("HĐ bán hàng chưa gắn HĐĐT · Đơn " + (order != null ? order.getOrderCode() : "—"))
                    .subtitle("Hóa đơn đã phát hành/xuất giao nhưng chưa có mã nhà cung cấp HĐĐT")
                    .counterpartyName(customerName)
                    .amount(amount(inv.getTotalAmount()))
                    .dueDate(inv.getDueDate() != null ? inv.getDueDate()
                            : (inv.getIssueDate() != null ? inv.getIssueDate().atZoneSameInstant(VIETNAM_ZONE).toLocalDate() : null))
                    .createdAt(inv.getIssueDate() != null ? inv.getIssueDate() : inv.getCreatedAt())
                    .priority("LOW")
                    .statusLabel("Chờ phát hành / gắn mã HĐĐT")
                    .requiresOwnerAction(false)
                    .targetRoute("/app/invoices")
                    .build());
        }

        combined.sort(Comparator.comparing(AccountingTaskItemResponse::createdAt,
                Comparator.nullsLast(Comparator.naturalOrder())));

        long totalCount = unallocatedReceipts.size() + pendingEInvoices.size();
        BigDecimal totalAmount = unallocatedReceipts.stream()
                .map(ReceiptWithRemaining::remainingAmount)
                .reduce(ZERO, BigDecimal::add)
                .add(pendingEInvoices.stream()
                        .map(inv -> amount(inv.getTotalAmount()))
                        .reduce(ZERO, BigDecimal::add));

        String bucketPriority = !unallocatedReceipts.isEmpty()
                ? "MEDIUM"
                : (pendingEInvoices.isEmpty() ? "LOW" : "LOW");
        String bucketRoute = unallocatedReceipts.isEmpty() && !pendingEInvoices.isEmpty()
                ? "/app/invoices"
                : defaultRoute;

        return AccountingTaskBucketResponse.builder()
                .bucketCode(code)
                .bucketTitle("Phiếu thu chờ phân bổ & HĐĐT")
                .description("Phiếu thu đã xác minh chưa phân bổ hóa đơn và hóa đơn bán hàng chưa gắn HĐĐT")
                .totalCount(totalCount)
                .totalAmount(totalAmount)
                .priority(bucketPriority)
                .targetRoute(bucketRoute)
                .items(combined.stream().limit(MAX_BUCKET_ITEMS).toList())
                .build();
    }

    // ── Smart Alerts Builder ────────────────────────────────────────────────

    private List<SmartAccountingAlertItem> buildSmartAlerts(
            long lowBalanceAccountCount, BigDecimal lowBalanceAmount,
            long ownerVoucherCount, BigDecimal ownerVoucherAmount,
            long pendingVoucherApprovalCount, BigDecimal pendingVoucherAmount,
            long pendingRefundCount, BigDecimal pendingRefundAmount,
            DebtAgingReportResponse arAging, BigDecimal overdueReceivablesAr,
            long unreconciledBankTransferCount, BigDecimal unreconciledBankTransferAmount,
            long unallocatedReceiptCount, BigDecimal unallocatedReceiptAmount,
            long pendingEInvoiceCount, long failedEInvoiceLogCount) {
        List<SmartAccountingAlertItem> alerts = new ArrayList<>();

        if (lowBalanceAccountCount > 0) {
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("LOW_CASH_BALANCE")
                    .severity("HIGH")
                    .title("Quỹ / TK ngân hàng dưới ngưỡng tồn tối thiểu")
                    .description("Có " + lowBalanceAccountCount + " tài khoản quỹ có số dư thấp hơn hoặc bằng ngưỡng cảnh báo.")
                    .count(lowBalanceAccountCount)
                    .amount(lowBalanceAmount)
                    .targetRoute("/app/payment-vouchers")
                    .build());
        }

        if (ownerVoucherCount > 0) {
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("OWNER_APPROVAL_VOUCHERS")
                    .severity("HIGH")
                    .title("Phiếu chi > 20 triệu chờ Chủ cửa hàng duyệt")
                    .description("Có " + ownerVoucherCount + " phiếu chi vượt ngưỡng 20.000.000 đ cần SHOP_OWNER phê duyệt.")
                    .count(ownerVoucherCount)
                    .amount(ownerVoucherAmount)
                    .targetRoute("/app/payment-vouchers")
                    .build());
        } else if (pendingVoucherApprovalCount > 0) {
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("PENDING_VOUCHER_APPROVAL")
                    .severity("MEDIUM")
                    .title("Phiếu chi chờ phê duyệt")
                    .description("Có " + pendingVoucherApprovalCount + " phiếu chi đang ở trạng thái chờ duyệt.")
                    .count(pendingVoucherApprovalCount)
                    .amount(pendingVoucherAmount)
                    .targetRoute("/app/payment-vouchers")
                    .build());
        }

        if (pendingRefundCount > 0) {
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("PENDING_CUSTOMER_REFUND")
                    .severity("HIGH")
                    .title("Hoàn tiền khách hàng chưa lập phiếu chi")
                    .description("Có " + pendingRefundCount + " khoản hoàn tiền đang chờ lập và chi tiền cho khách.")
                    .count(pendingRefundCount)
                    .amount(pendingRefundAmount)
                    .targetRoute("/app/payment-vouchers")
                    .build());
        }

        if (overdueReceivablesAr.compareTo(ZERO) > 0) {
            long overdueArPartners = arAging != null && arAging.rows() != null
                    ? arAging.rows().stream().filter(r -> r.maxOverdueDays() > 0).count()
                    : 0;
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("OVERDUE_AR")
                    .severity("MEDIUM")
                    .title("Công nợ phải thu khách hàng quá hạn")
                    .description("Có " + overdueArPartners + " khách hàng có hóa đơn quá hạn thanh toán.")
                    .count(overdueArPartners)
                    .amount(overdueReceivablesAr)
                    .targetRoute("/app/customer-debts")
                    .build());
        }

        if (unreconciledBankTransferCount > 0) {
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("UNRECONCILED_BANK_TRANSFER")
                    .severity("MEDIUM")
                    .title("Chuyển khoản khách hàng chờ xác minh")
                    .description("Có " + unreconciledBankTransferCount + " giao dịch chuyển khoản đang chờ đối chiếu sao kê.")
                    .count(unreconciledBankTransferCount)
                    .amount(unreconciledBankTransferAmount)
                    .targetRoute("/app/payment-verifications")
                    .build());
        }

        if (unallocatedReceiptCount > 0) {
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("UNALLOCATED_RECEIPTS")
                    .severity("INFO")
                    .title("Phiếu thu đã xác minh chờ phân bổ hóa đơn")
                    .description("Có " + unallocatedReceiptCount + " phiếu thu còn số dư chưa phân bổ vào hóa đơn.")
                    .count(unallocatedReceiptCount)
                    .amount(unallocatedReceiptAmount)
                    .targetRoute("/app/payment-allocations")
                    .build());
        }

        if (pendingEInvoiceCount > 0 || failedEInvoiceLogCount > 0) {
            long count = pendingEInvoiceCount > 0 ? pendingEInvoiceCount : failedEInvoiceLogCount;
            alerts.add(SmartAccountingAlertItem.builder()
                    .alertCode("EINVOICE_ATTENTION")
                    .severity(failedEInvoiceLogCount > 0 ? "MEDIUM" : "INFO")
                    .title(failedEInvoiceLogCount > 0
                            ? "Hóa đơn điện tử có lượt phát hành lỗi / chờ xử lý"
                            : "Hóa đơn bán hàng chờ phát hành / gắn mã HĐĐT")
                    .description(pendingEInvoiceCount + " hóa đơn chờ gắn HĐĐT"
                            + (failedEInvoiceLogCount > 0 ? " · " + failedEInvoiceLogCount + " log lỗi gần đây." : "."))
                    .count(count)
                    .amount(ZERO)
                    .targetRoute("/app/invoices")
                    .build());
        }

        return alerts;
    }

    // ── Data Loading Helpers ────────────────────────────────────────────────

    private CashflowTotals computeTodayCashflow(LocalDate today, CashAccount selectedAccount) {
        boolean includeReceipts = true;
        String expectedMethod = null;
        UUID cashAccountId = selectedAccount != null ? selectedAccount.getCashAccountId() : null;
        if (selectedAccount != null) {
            expectedMethod = selectedAccount.getAccountType() == CashAccountType.CASH ? "CASH" : "BANK_TRANSFER";
            includeReceipts = Boolean.TRUE.equals(selectedAccount.getIsDefault())
                    || cashAccountRepository.findFirstByAccountTypeAndIsDefaultTrueAndStatus(
                            selectedAccount.getAccountType(), CashAccountStatus.ACTIVE).isEmpty();
        }

        BigDecimal inflow = ZERO;
        if (includeReceipts) {
            for (Transaction receipt : loadVerifiedReceipts()) {
                BigDecimal amt = amount(receipt.getAmount());
                if (amt.compareTo(ZERO) <= 0) {
                    continue;
                }
                if (expectedMethod != null && !expectedMethod.equalsIgnoreCase(receipt.getPaymentMethod())) {
                    continue;
                }
                if (today.equals(postingDateOf(receipt))) {
                    inflow = inflow.add(amt);
                }
            }
        }

        BigDecimal outflow = ZERO;
        List<PaymentVoucher> paidToday = safeList(paymentVoucherRepository
                .findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(PaymentVoucherStatus.PAID, today, today));
        for (PaymentVoucher voucher : paidToday) {
            if (voucher.getStatus() != PaymentVoucherStatus.PAID || !today.equals(voucher.getVoucherDate())) {
                continue;
            }
            BigDecimal amt = amount(voucher.getAmount());
            if (amt.compareTo(ZERO) <= 0) {
                continue;
            }
            if (cashAccountId == null) {
                if (voucher.getVoucherCategory() != PaymentVoucherCategory.INTERNAL_TRANSFER) {
                    outflow = outflow.add(amt);
                }
            } else {
                if (cashAccountId.equals(voucher.getCashAccountId())) {
                    outflow = outflow.add(amt);
                }
                if (voucher.getVoucherCategory() == PaymentVoucherCategory.INTERNAL_TRANSFER
                        && cashAccountId.equals(voucher.getTargetCashAccountId())) {
                    inflow = inflow.add(amt);
                }
            }
        }
        return new CashflowTotals(inflow, outflow);
    }

    private List<Transaction> loadVerifiedReceipts() {
        Specification<Transaction> spec = (root, query, cb) -> cb.and(
                cb.equal(cb.upper(root.<String>get("transactionType")), "RECEIPT"),
                cb.equal(cb.upper(root.<String>get("status")), "VERIFIED"));
        return safeList(transactionRepository.findAll(spec)).stream()
                .filter(tx -> "RECEIPT".equalsIgnoreCase(tx.getTransactionType()))
                .filter(tx -> "VERIFIED".equalsIgnoreCase(tx.getStatus()))
                .toList();
    }

    private List<Transaction> loadPendingBankTransfers() {
        Specification<Transaction> spec = (root, query, cb) -> cb.and(
                cb.equal(cb.upper(root.<String>get("transactionType")), "RECEIPT"),
                cb.equal(cb.upper(root.<String>get("paymentMethod")), "BANK_TRANSFER"),
                cb.equal(cb.upper(root.<String>get("status")), "PENDING"));
        return safeList(transactionRepository.findAll(spec, Sort.by(Sort.Direction.ASC, "transactionDate"))).stream()
                .filter(tx -> "RECEIPT".equalsIgnoreCase(tx.getTransactionType()))
                .filter(tx -> "BANK_TRANSFER".equalsIgnoreCase(tx.getPaymentMethod()))
                .filter(tx -> "PENDING".equalsIgnoreCase(tx.getStatus()))
                .toList();
    }

    private List<Transaction> loadPendingRefundCandidates() {
        Specification<Transaction> spec = (root, query, cb) -> cb.and(
                cb.equal(cb.upper(root.<String>get("transactionType")), "EXPENSE"),
                cb.equal(cb.upper(root.<String>get("category")), "CUSTOMER_REFUND"),
                cb.equal(cb.upper(root.<String>get("status")), "PENDING"));
        List<Transaction> pendingRefunds = safeList(transactionRepository.findAll(
                spec, Sort.by(Sort.Direction.ASC, "transactionDate"))).stream()
                .filter(tx -> "EXPENSE".equalsIgnoreCase(tx.getTransactionType()))
                .filter(tx -> "CUSTOMER_REFUND".equalsIgnoreCase(tx.getCategory()))
                .filter(tx -> "PENDING".equalsIgnoreCase(tx.getStatus()))
                .toList();
        if (pendingRefunds.isEmpty()) {
            return List.of();
        }
        List<UUID> txIds = pendingRefunds.stream().map(Transaction::getTransactionId).filter(Objects::nonNull).toList();
        Set<UUID> activeLinkedTxIds = txIds.isEmpty()
                ? Collections.emptySet()
                : safeList(paymentVoucherRepository.findByLinkedRefundTransactionIdIn(txIds)).stream()
                        .filter(v -> !INACTIVE_VOUCHER_STATUSES.contains(v.getStatus()))
                        .map(PaymentVoucher::getLinkedRefundTransactionId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        return pendingRefunds.stream()
                .filter(tx -> !activeLinkedTxIds.contains(tx.getTransactionId()))
                .toList();
    }

    private List<ReceiptWithRemaining> loadUnallocatedVerifiedReceipts() {
        List<Transaction> verifiedOrderReceipts = loadVerifiedReceipts().stream()
                .filter(tx -> tx.getOrderId() != null && amount(tx.getAmount()).compareTo(ZERO) > 0)
                .toList();
        if (verifiedOrderReceipts.isEmpty()) {
            return List.of();
        }
        Set<UUID> orderIds = verifiedOrderReceipts.stream()
                .map(Transaction::getOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Order> ordersById = loadOrdersById(orderIds);
        List<Transaction> activeOrderReceipts = verifiedOrderReceipts.stream()
                .filter(tx -> {
                    Order order = ordersById.get(tx.getOrderId());
                    return order == null || !"CANCELLED".equalsIgnoreCase(order.getOrderStatus());
                })
                .toList();
        if (activeOrderReceipts.isEmpty()) {
            return List.of();
        }
        List<UUID> txIds = activeOrderReceipts.stream()
                .map(Transaction::getTransactionId)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, BigDecimal> allocatedByTx = txIds.isEmpty()
                ? Collections.emptyMap()
                : safeList(paymentInvoiceAllocationRepository
                        .findByTransactionIdInAndAllocationStatus(txIds, PaymentAllocationStatus.ACTIVE))
                        .stream()
                        .collect(Collectors.groupingBy(
                                PaymentInvoiceAllocation::getTransactionId,
                                Collectors.reducing(ZERO, a -> amount(a.getAllocatedAmount()), BigDecimal::add)));
        Map<UUID, BigDecimal> refundedByTx = txIds.isEmpty()
                ? Collections.emptyMap()
                : safeList(paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(txIds))
                        .stream()
                        .collect(Collectors.groupingBy(
                                PaymentReceiptRefundSettlement::getReceiptTransactionId,
                                Collectors.reducing(ZERO, s -> amount(s.getSettledAmount()), BigDecimal::add)));

        List<ReceiptWithRemaining> result = new ArrayList<>();
        for (Transaction tx : activeOrderReceipts) {
            BigDecimal used = allocatedByTx.getOrDefault(tx.getTransactionId(), ZERO)
                    .add(refundedByTx.getOrDefault(tx.getTransactionId(), ZERO));
            BigDecimal rem = amount(tx.getAmount()).subtract(used);
            if (rem.compareTo(ZERO) > 0) {
                result.add(new ReceiptWithRemaining(tx, rem));
            }
        }
        result.sort(Comparator.comparing(r -> r.transaction().getTransactionDate(),
                Comparator.nullsLast(Comparator.naturalOrder())));
        return result;
    }

    private List<PaymentVoucher> loadVouchersByStatus(PaymentVoucherStatus status) {
        Specification<PaymentVoucher> spec = (root, query, cb) -> cb.equal(root.get("status"), status);
        return safeList(paymentVoucherRepository.findAll(spec)).stream()
                .filter(v -> v.getStatus() == status)
                .toList();
    }

    private List<SalesInvoice> loadPendingElectronicInvoices() {
        Specification<SalesInvoice> spec = (root, query, cb) -> cb.and(
                cb.upper(root.get("status")).in(List.of("ISSUED", "DISPATCHED")),
                cb.or(
                        cb.isNull(root.get("providerInvoiceId")),
                        cb.equal(cb.trim(root.get("providerInvoiceId")), ""),
                        cb.isNull(root.get("signedAt"))));
        return safeList(salesInvoiceRepository.findAll(spec)).stream()
                .filter(si -> si.getStatus() != null
                        && ("ISSUED".equalsIgnoreCase(si.getStatus().trim())
                        || "DISPATCHED".equalsIgnoreCase(si.getStatus().trim())))
                .filter(si -> si.getProviderInvoiceId() == null
                        || si.getProviderInvoiceId().isBlank()
                        || si.getSignedAt() == null)
                .sorted(Comparator.comparing(SalesInvoice::getIssueDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private Map<UUID, Customer> loadCustomersById(Set<UUID> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(customerRepository.findAllById(ids)).stream()
                .collect(Collectors.toMap(Customer::getCustomerId, c -> c, (a, b) -> a));
    }

    private Map<UUID, Order> loadOrdersById(Set<UUID> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(orderRepository.findAllById(ids)).stream()
                .collect(Collectors.toMap(Order::getOrderId, o -> o, (a, b) -> a));
    }

    // ── Cashflow Period & Calculation Helpers ───────────────────────────────

    private LocalDate defaultCashflowFrom(String granularity, LocalDate to) {
        return switch (granularity) {
            case "DAY" -> to.minusDays(29);
            case "WEEK" -> to.minusWeeks(11);
            case "MONTH", "QUARTER" -> to.withDayOfYear(1);
            case "YEAR" -> to.minusYears(2).withDayOfYear(1);
            default -> to.withDayOfMonth(1);
        };
    }

    private void prepopulateBucketsIfBounded(
            Map<String, CashflowAccumulator> buckets,
            String granularity,
            LocalDate from,
            LocalDate to) {
        LocalDate cursor = from;
        int safety = 0;
        while (!cursor.isAfter(to) && safety <= MAX_PREPOPULATED_BUCKETS) {
            PeriodKeyLabel kl = resolvePeriodKeyLabel(cursor, granularity);
            buckets.computeIfAbsent(kl.key(), k -> new CashflowAccumulator(kl.key(), kl.label()));
            cursor = advanceCursor(cursor, granularity);
            safety++;
        }
        if (safety > MAX_PREPOPULATED_BUCKETS) {
            buckets.clear();
        }
    }

    private LocalDate advanceCursor(LocalDate cursor, String granularity) {
        return switch (granularity) {
            case "DAY" -> cursor.plusDays(1);
            case "WEEK" -> cursor.plusWeeks(1);
            case "MONTH" -> cursor.plusMonths(1).withDayOfMonth(1);
            case "QUARTER" -> cursor.plusMonths(3).withDayOfMonth(1);
            case "YEAR" -> cursor.plusYears(1).withDayOfYear(1);
            default -> cursor.plusDays(1);
        };
    }

    private PeriodKeyLabel resolvePeriodKeyLabel(LocalDate date, String granularity) {
        return switch (granularity) {
            case "DAY" -> new PeriodKeyLabel(date.toString(), VN_DATE_FMT.format(date));
            case "WEEK" -> {
                int weekYear = date.get(IsoFields.WEEK_BASED_YEAR);
                int week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                yield new PeriodKeyLabel(
                        String.format("%d-W%02d", weekYear, week),
                        String.format("Tuần %02d/%d", week, weekYear));
            }
            case "MONTH" -> new PeriodKeyLabel(
                    String.format("%d-%02d", date.getYear(), date.getMonthValue()),
                    String.format("T%02d/%d", date.getMonthValue(), date.getYear()));
            case "QUARTER" -> {
                int q = (date.getMonthValue() - 1) / 3 + 1;
                yield new PeriodKeyLabel(date.getYear() + "-Q" + q, "Quý " + q + "/" + date.getYear());
            }
            case "YEAR" -> new PeriodKeyLabel(String.valueOf(date.getYear()), "Năm " + date.getYear());
            default -> new PeriodKeyLabel(date.toString(), VN_DATE_FMT.format(date));
        };
    }

    private long countHighPriorityTasks(
            List<PaymentVoucher> pendingVouchers,
            List<Transaction> pendingRefunds,
            List<Transaction> pendingBankTransfers) {
        long count = 0;
        count += pendingVouchers.stream().filter(this::requiresOwnerApproval).count();
        count += pendingRefunds.size();
        count += pendingBankTransfers.size();
        return count;
    }

    private boolean requiresOwnerApproval(PaymentVoucher voucher) {
        return Boolean.TRUE.equals(voucher.getRequiresOwnerApproval())
                || amount(voucher.getAmount()).compareTo(OWNER_APPROVAL_THRESHOLD) > 0;
    }

    private static BigDecimal sumOverdueFromAging(DebtAgingReportResponse aging) {
        if (aging == null) {
            return ZERO;
        }
        return amount(aging.totalOverdue1To30())
                .add(amount(aging.totalOverdue31To60()))
                .add(amount(aging.totalOverdue61To90()))
                .add(amount(aging.totalOverdueOver90()));
    }

    private static BigDecimal sumVouchers(List<PaymentVoucher> vouchers) {
        return vouchers.stream()
                .map(v -> amount(v.getAmount()))
                .reduce(ZERO, BigDecimal::add);
    }

    private static BigDecimal sumTransactions(List<Transaction> txs) {
        return txs.stream()
                .map(t -> amount(t.getAmount()))
                .reduce(ZERO, BigDecimal::add);
    }

    private static LocalDate postingDateOf(Transaction tx) {
        OffsetDateTime dt = tx.getApprovedAt() != null ? tx.getApprovedAt() : tx.getTransactionDate();
        return dt != null ? dt.atZoneSameInstant(VIETNAM_ZONE).toLocalDate() : null;
    }

    private static BigDecimal amount(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private static <T> List<T> safeList(List<T> input) {
        return input == null ? Collections.emptyList() : input;
    }

    private record PeriodKeyLabel(String key, String label) {}

    private record CashflowTotals(BigDecimal inflow, BigDecimal outflow) {}

    private record ReceiptWithRemaining(Transaction transaction, BigDecimal remainingAmount) {}

    private static final class CashflowAccumulator {
        private final String key;
        private final String label;
        private BigDecimal inflow = ZERO;
        private BigDecimal outflow = ZERO;

        private CashflowAccumulator(String key, String label) {
            this.key = key;
            this.label = label;
        }

        void addInflow(BigDecimal value) {
            this.inflow = this.inflow.add(amount(value));
        }

        void addOutflow(BigDecimal value) {
            this.outflow = this.outflow.add(amount(value));
        }

        AccountingCashflowPointResponse toResponse() {
            return AccountingCashflowPointResponse.builder()
                    .periodKey(key)
                    .periodLabel(label)
                    .inflow(inflow)
                    .outflow(outflow)
                    .netFlow(inflow.subtract(outflow))
                    .build();
        }
    }
}
