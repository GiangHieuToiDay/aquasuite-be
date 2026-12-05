package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.finance.request.ConfirmVoucherPaidRequest;
import com.aquasuite.ims.dto.finance.request.CreateCashAccountRequest;
import com.aquasuite.ims.dto.finance.request.CreatePaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.UpdateCashAccountRequest;
import com.aquasuite.ims.dto.finance.request.UpdatePaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.VoucherActionReasonRequest;
import com.aquasuite.ims.dto.finance.request.VoucherSupplierAllocationItemRequest;
import com.aquasuite.ims.dto.finance.response.CashAccountLedgerResponse;
import com.aquasuite.ims.dto.finance.response.CashAccountResponse;
import com.aquasuite.ims.dto.finance.response.CashLedgerEntryResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherDetailResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherDetailResponse.OfficialFormMetadata;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherListItemResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherStatsResponse;
import com.aquasuite.ims.dto.finance.response.RefundCandidateResponse;
import com.aquasuite.ims.dto.finance.response.VoucherAllocationLineResponse;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.finance.AccountsPayableErrorCode;
import com.aquasuite.ims.exception.finance.PaymentVoucherErrorCode;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.repository.finance.CashAccountRepository;
import com.aquasuite.ims.repository.finance.PaymentVoucherRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceRepository;
import com.aquasuite.ims.repository.finance.SupplierPaymentAllocationRepository;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.service.finance.PaymentVoucherService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.util.PageableUtils;
import com.aquasuite.ims.util.StoreDocumentProfile;
import com.aquasuite.ims.util.VietnameseMoneyTextUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PaymentVoucherServiceImpl implements PaymentVoucherService {

    private static final BigDecimal OWNER_APPROVAL_THRESHOLD = new BigDecimal("20000000");
    private static final BigDecimal DEFAULT_MIN_ALERT_BALANCE = new BigDecimal("5000000.00");
    private static final String DEFAULT_VOUCHER_BOOK = "SQ-2026";
    private static final String PAYER_COMPANY_NAME = StoreDocumentProfile.STORE_NAME;
    private static final String CIRCULAR_REFERENCE =
            "Ban hành kèm theo Thông tư số 99/2025/TT-BTC ngày 27/10/2025 của Bộ Tài chính (tham chiếu TT 133/2016/TT-BTC)";
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter CODE_MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyyMM");
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "voucherDate", "voucherCode", "amount", "status", "voucherCategory", "createdAt", "paidAt");
    private static final List<PaymentVoucherStatus> INACTIVE_VOUCHER_STATUSES = List.of(
            PaymentVoucherStatus.REJECTED, PaymentVoucherStatus.CANCELLED, PaymentVoucherStatus.VOIDED);

    private final CashAccountRepository cashAccountRepository;
    private final PaymentVoucherRepository paymentVoucherRepository;
    private final SupplierInvoiceRepository supplierInvoiceRepository;
    private final SupplierPaymentAllocationRepository supplierPaymentAllocationRepository;
    private final TransactionRepository transactionRepository;
    private final PaymentSettlementServiceImpl paymentSettlementService;
    private final IamQueryService iamQueryService;
    private final SupplierRepository supplierRepository;
    private final CustomerRepository customerRepository;
    private final OrderRepository orderRepository;

    // ── Cash Accounts (S07-DN / S08-DN) ────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<CashAccountResponse> listCashAccounts() {
        return cashAccountRepository.findAllByOrderByAccountTypeAscIsDefaultDescAccountCodeAsc().stream()
                .map(this::toCashAccountResponse)
                .toList();
    }

    @Override
    @Transactional
    public CashAccountResponse createCashAccount(CreateCashAccountRequest request) {
        String code = request.getAccountCode().trim().toUpperCase(Locale.ROOT);
        if (cashAccountRepository.existsByAccountCodeIgnoreCase(code)) {
            throw new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_CODE_EXISTS, code);
        }
        boolean makeDefault = Boolean.TRUE.equals(request.getIsDefault());
        if (makeDefault) {
            clearDefaultForType(request.getAccountType(), null);
        }
        BigDecimal opening = nonNullZero(request.getOpeningBalance());
        BigDecimal minAlert = request.getMinAlertBalance() != null
                ? request.getMinAlertBalance()
                : DEFAULT_MIN_ALERT_BALANCE;

        CashAccount account = CashAccount.builder()
                .cashAccountId(UUID.randomUUID())
                .accountCode(code)
                .accountName(request.getAccountName().trim())
                .accountType(request.getAccountType())
                .bankName(trimToNull(request.getBankName()))
                .bankBranch(trimToNull(request.getBankBranch()))
                .bankAccountNo(trimToNull(request.getBankAccountNo()))
                .accountHolder(trimToNull(request.getAccountHolder()))
                .openingBalance(opening)
                .currentBalance(opening)
                .minAlertBalance(minAlert)
                .isDefault(makeDefault)
                .status(CashAccountStatus.ACTIVE)
                .note(trimToNull(request.getNote()))
                .build();
        return toCashAccountResponse(cashAccountRepository.save(account));
    }

    @Override
    @Transactional
    public CashAccountResponse updateCashAccount(UUID cashAccountId, UpdateCashAccountRequest request) {
        CashAccount account = cashAccountRepository.findByIdForUpdate(cashAccountId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));

        if (request.getAccountName() != null && !request.getAccountName().isBlank()) {
            account.setAccountName(request.getAccountName().trim());
        }
        if (request.getBankName() != null) {
            account.setBankName(trimToNull(request.getBankName()));
        }
        if (request.getBankBranch() != null) {
            account.setBankBranch(trimToNull(request.getBankBranch()));
        }
        if (request.getBankAccountNo() != null) {
            account.setBankAccountNo(trimToNull(request.getBankAccountNo()));
        }
        if (request.getAccountHolder() != null) {
            account.setAccountHolder(trimToNull(request.getAccountHolder()));
        }
        if (request.getMinAlertBalance() != null) {
            account.setMinAlertBalance(request.getMinAlertBalance());
        }
        if (request.getStatus() != null) {
            account.setStatus(request.getStatus());
        }
        if (request.getNote() != null) {
            account.setNote(trimToNull(request.getNote()));
        }
        if (Boolean.TRUE.equals(request.getIsDefault())) {
            clearDefaultForType(account.getAccountType(), account.getCashAccountId());
            account.setIsDefault(true);
        } else if (Boolean.FALSE.equals(request.getIsDefault())) {
            account.setIsDefault(false);
        }
        return toCashAccountResponse(cashAccountRepository.save(account));
    }

    @Override
    @Transactional(readOnly = true)
    public CashAccountLedgerResponse getCashAccountLedger(UUID cashAccountId, LocalDate from, LocalDate to) {
        CashAccount account = cashAccountRepository.findById(cashAccountId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));

        LocalDate effectiveTo = to != null ? to : LocalDate.now();
        LocalDate effectiveFrom = from != null ? from : effectiveTo.withDayOfMonth(1);
        PageableUtils.validateDateRange(effectiveFrom, effectiveTo);

        String expectedMethod = account.getAccountType() == CashAccountType.CASH ? "CASH" : "BANK_TRANSFER";
        boolean includeCustomerReceipts = Boolean.TRUE.equals(account.getIsDefault())
                || cashAccountRepository.findFirstByAccountTypeAndIsDefaultTrueAndStatus(
                        account.getAccountType(), CashAccountStatus.ACTIVE).isEmpty();

        BigDecimal prePeriodInflow = BigDecimal.ZERO;
        BigDecimal prePeriodOutflow = BigDecimal.ZERO;
        List<CashLedgerEntryResponse> entries = new ArrayList<>();

        if (includeCustomerReceipts) {
            Specification<Transaction> receiptSpec = (root, query, cb) -> cb.and(
                    cb.equal(cb.upper(root.<String>get("transactionType")), "RECEIPT"),
                    cb.equal(cb.upper(root.<String>get("status")), "VERIFIED"),
                    cb.equal(cb.upper(root.<String>get("paymentMethod")), expectedMethod));
            List<Transaction> receipts = transactionRepository.findAll(receiptSpec);
            Set<UUID> customerIds = receipts.stream()
                    .map(Transaction::getCustomerId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<UUID, Customer> customerMap = loadCustomerMap(customerIds);

            for (Transaction receipt : receipts) {
                BigDecimal amount = nonNullZero(receipt.getAmount());
                if (amount.signum() <= 0) {
                    continue;
                }
                OffsetDateTime postedAt = receipt.getApprovedAt() != null
                        ? receipt.getApprovedAt()
                        : receipt.getTransactionDate();
                LocalDate entryDate = toVietnamDate(postedAt);
                if (entryDate.isBefore(effectiveFrom)) {
                    prePeriodInflow = prePeriodInflow.add(amount);
                } else if (!entryDate.isAfter(effectiveTo)) {
                    Customer customer = receipt.getCustomerId() != null ? customerMap.get(receipt.getCustomerId()) : null;
                    String counterparty = customer != null
                            ? customer.getCustomerName()
                            : "Khách hàng";
                    entries.add(CashLedgerEntryResponse.builder()
                            .entryId(receipt.getTransactionId())
                            .entryDate(entryDate)
                            .postedAt(postedAt)
                            .direction("INFLOW")
                            .sourceType("RECEIPT")
                            .documentCode(receipt.getTransactionCode())
                            .category(receipt.getCategory())
                            .counterpartyName(counterparty)
                            .description(receipt.getDescription() != null && !receipt.getDescription().isBlank()
                                    ? receipt.getDescription()
                                    : "Thu tiền đơn hàng")
                            .debitAccount(account.getAccountType() == CashAccountType.CASH ? "111" : "112")
                            .creditAccount("131")
                            .inflowAmount(amount)
                            .outflowAmount(BigDecimal.ZERO)
                            .bankReferenceNo(receipt.getReferenceNo())
                            .build());
                }
            }
        }

        Specification<PaymentVoucher> voucherSpec = (root, query, cb) -> cb.and(
                cb.equal(root.get("status"), PaymentVoucherStatus.PAID),
                cb.lessThanOrEqualTo(root.<LocalDate>get("voucherDate"), effectiveTo),
                cb.or(
                        cb.equal(root.get("cashAccountId"), cashAccountId),
                        cb.equal(root.get("targetCashAccountId"), cashAccountId)));
        List<PaymentVoucher> paidVouchers = paymentVoucherRepository.findAll(voucherSpec);
        Set<UUID> relatedAccountIds = new HashSet<>();
        for (PaymentVoucher v : paidVouchers) {
            if (v.getCashAccountId() != null) {
                relatedAccountIds.add(v.getCashAccountId());
            }
            if (v.getTargetCashAccountId() != null) {
                relatedAccountIds.add(v.getTargetCashAccountId());
            }
        }
        Map<UUID, CashAccount> accountMap = relatedAccountIds.isEmpty()
                ? Map.of()
                : cashAccountRepository.findAllById(relatedAccountIds).stream()
                        .collect(Collectors.toMap(CashAccount::getCashAccountId, Function.identity()));

        for (PaymentVoucher voucher : paidVouchers) {
            BigDecimal amount = nonNullZero(voucher.getAmount());
            LocalDate entryDate = voucher.getVoucherDate() != null
                    ? voucher.getVoucherDate()
                    : toVietnamDate(voucher.getPaidAt());
            OffsetDateTime postedAt = voucher.getPaidAt() != null ? voucher.getPaidAt() : voucher.getCreatedAt();
            boolean isOutflow = cashAccountId.equals(voucher.getCashAccountId());
            boolean isTransferIn = voucher.getVoucherCategory() == PaymentVoucherCategory.INTERNAL_TRANSFER
                    && cashAccountId.equals(voucher.getTargetCashAccountId());

            if (entryDate.isBefore(effectiveFrom)) {
                if (isOutflow) {
                    prePeriodOutflow = prePeriodOutflow.add(amount);
                }
                if (isTransferIn) {
                    prePeriodInflow = prePeriodInflow.add(amount);
                }
                continue;
            }
            if (!entryDate.isAfter(effectiveTo)) {
                if (isOutflow) {
                    entries.add(CashLedgerEntryResponse.builder()
                            .entryId(voucher.getVoucherId())
                            .entryDate(entryDate)
                            .postedAt(postedAt)
                            .direction("OUTFLOW")
                            .sourceType(voucher.getVoucherCategory() == PaymentVoucherCategory.INTERNAL_TRANSFER
                                    ? "INTERNAL_TRANSFER_OUT"
                                    : "VOUCHER")
                            .documentCode(voucher.getVoucherCode())
                            .category(voucher.getVoucherCategory().name())
                            .counterpartyName(voucher.getRecipientName())
                            .description(voucher.getReason())
                            .debitAccount(voucher.getDebitAccount())
                            .creditAccount(voucher.getCreditAccount())
                            .inflowAmount(BigDecimal.ZERO)
                            .outflowAmount(amount)
                            .bankReferenceNo(voucher.getBankReferenceNo())
                            .build());
                }
                if (isTransferIn) {
                    CashAccount sourceAcc = accountMap.get(voucher.getCashAccountId());
                    String sourceName = sourceAcc != null ? sourceAcc.getAccountName() : "Quỹ nội bộ chuyển đến";
                    entries.add(CashLedgerEntryResponse.builder()
                            .entryId(voucher.getVoucherId())
                            .entryDate(entryDate)
                            .postedAt(postedAt)
                            .direction("INFLOW")
                            .sourceType("INTERNAL_TRANSFER_IN")
                            .documentCode(voucher.getVoucherCode())
                            .category(voucher.getVoucherCategory().name())
                            .counterpartyName(sourceName)
                            .description(voucher.getReason())
                            .debitAccount(voucher.getDebitAccount())
                            .creditAccount(voucher.getCreditAccount())
                            .inflowAmount(amount)
                            .outflowAmount(BigDecimal.ZERO)
                            .bankReferenceNo(voucher.getBankReferenceNo())
                            .build());
                }
            }
        }

        entries.sort(Comparator.comparing(CashLedgerEntryResponse::getEntryDate)
                .thenComparing(CashLedgerEntryResponse::getPostedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(CashLedgerEntryResponse::getDocumentCode, Comparator.nullsLast(Comparator.naturalOrder())));

        BigDecimal openingBalance = nonNullZero(account.getOpeningBalance())
                .add(prePeriodInflow)
                .subtract(prePeriodOutflow);
        BigDecimal running = openingBalance;
        BigDecimal totalInflow = BigDecimal.ZERO;
        BigDecimal totalOutflow = BigDecimal.ZERO;

        for (CashLedgerEntryResponse entry : entries) {
            BigDecimal in = nonNullZero(entry.getInflowAmount());
            BigDecimal out = nonNullZero(entry.getOutflowAmount());
            totalInflow = totalInflow.add(in);
            totalOutflow = totalOutflow.add(out);
            running = running.add(in).subtract(out);
            entry.setRunningBalance(running);
        }

        return CashAccountLedgerResponse.builder()
                .account(toCashAccountResponse(account))
                .ledgerBookCode(account.getAccountType() == CashAccountType.CASH ? "S07-DN" : "S08-DN")
                .fromDate(effectiveFrom)
                .toDate(effectiveTo)
                .openingBalance(openingBalance)
                .totalInflow(totalInflow)
                .totalOutflow(totalOutflow)
                .closingBalance(running)
                .entries(entries)
                .build();
    }

    // ── Payment Vouchers Query & KPIs ──────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PaymentVoucherListItemResponse> listVouchers(
            PaymentVoucherStatus status,
            PaymentVoucherCategory voucherCategory,
            UUID cashAccountId,
            Boolean isPnlCounted,
            String keyword,
            LocalDate from,
            LocalDate to,
            int page,
            int size,
            String sortBy,
            String direction) {
        PageableUtils.validateDateRange(from, to);
        Pageable pageable = PageableUtils.createPageable(
                page, size, sortBy, direction, ALLOWED_SORT_FIELDS, "voucherDate", Sort.Direction.DESC);

        Specification<PaymentVoucher> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (voucherCategory != null) {
                predicates.add(cb.equal(root.get("voucherCategory"), voucherCategory));
            }
            if (cashAccountId != null) {
                predicates.add(cb.equal(root.get("cashAccountId"), cashAccountId));
            }
            if (isPnlCounted != null) {
                predicates.add(cb.equal(root.get("isPnlCounted"), isPnlCounted));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<LocalDate>get("voucherDate"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.<LocalDate>get("voucherDate"), to));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLike(keyword.trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.<String>get("voucherCode")), pattern, '!'),
                        cb.like(cb.lower(root.<String>get("recipientName")), pattern, '!'),
                        cb.like(cb.lower(root.<String>get("reason")), pattern, '!'),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("bankReferenceNo"), "")), pattern, '!')));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<PaymentVoucher> voucherPage = paymentVoucherRepository.findAll(spec, pageable);
        List<PaymentVoucher> content = voucherPage.getContent();
        VoucherLookupBundle lookups = loadVoucherLookups(content);

        return PageResponse.from(voucherPage, v -> toListItemResponse(v, lookups));
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentVoucherStatsResponse getVoucherStats(LocalDate from, LocalDate to) {
        LocalDate effectiveTo = to != null ? to : LocalDate.now();
        LocalDate effectiveFrom = from != null ? from : effectiveTo.withDayOfMonth(1);
        PageableUtils.validateDateRange(effectiveFrom, effectiveTo);

        long draftCount = paymentVoucherRepository.countByStatus(PaymentVoucherStatus.DRAFT);

        Specification<PaymentVoucher> pendingSpec = (root, q, cb) ->
                cb.equal(root.get("status"), PaymentVoucherStatus.PENDING_APPROVAL);
        List<PaymentVoucher> pendingVouchers = paymentVoucherRepository.findAll(pendingSpec);
        BigDecimal pendingAmount = sumVoucherAmounts(pendingVouchers);

        Specification<PaymentVoucher> approvedSpec = (root, q, cb) ->
                cb.equal(root.get("status"), PaymentVoucherStatus.APPROVED);
        List<PaymentVoucher> approvedVouchers = paymentVoucherRepository.findAll(approvedSpec);
        BigDecimal approvedAmount = sumVoucherAmounts(approvedVouchers);

        List<PaymentVoucher> paidInPeriod = paymentVoucherRepository
                .findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
                        PaymentVoucherStatus.PAID, effectiveFrom, effectiveTo);
        long paidInPeriodCount = paidInPeriod.stream()
                .filter(v -> v.getVoucherCategory() != PaymentVoucherCategory.INTERNAL_TRANSFER)
                .count();
        BigDecimal paidAmount = nonNullZero(paymentVoucherRepository.sumExternalDisbursements(effectiveFrom, effectiveTo));
        BigDecimal paidPnlAmount = nonNullZero(paymentVoucherRepository.sumPaidPnlExpenses(effectiveFrom, effectiveTo));

        List<RefundCandidateResponse> refundCandidates = listRefundCandidates();
        BigDecimal refundCandidatesAmount = refundCandidates.stream()
                .map(RefundCandidateResponse::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long lowBalanceAccountsCount = cashAccountRepository
                .findByStatusOrderByAccountTypeAscIsDefaultDescAccountCodeAsc(CashAccountStatus.ACTIVE).stream()
                .filter(a -> nonNullZero(a.getCurrentBalance()).compareTo(nonNullZero(a.getMinAlertBalance())) <= 0)
                .count();

        return PaymentVoucherStatsResponse.builder()
                .draftCount(draftCount)
                .pendingApprovalCount(pendingVouchers.size())
                .pendingApprovalAmount(pendingAmount)
                .approvedAwaitPaymentCount(approvedVouchers.size())
                .approvedAwaitPaymentAmount(approvedAmount)
                .paidInPeriodCount(paidInPeriodCount)
                .paidInPeriodAmount(paidAmount)
                .paidPnlExpenseAmount(paidPnlAmount)
                .pendingRefundCandidatesCount(refundCandidates.size())
                .pendingRefundCandidatesAmount(refundCandidatesAmount)
                .lowBalanceAccountsCount(lowBalanceAccountsCount)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundCandidateResponse> listRefundCandidates() {
        Specification<Transaction> spec = (root, query, cb) -> cb.and(
                cb.equal(cb.upper(root.<String>get("transactionType")), "EXPENSE"),
                cb.equal(cb.upper(root.<String>get("category")), "CUSTOMER_REFUND"),
                cb.equal(cb.upper(root.<String>get("status")), "PENDING"));
        List<Transaction> pendingRefunds = transactionRepository.findAll(
                spec, Sort.by(Sort.Direction.ASC, "transactionDate"));
        if (pendingRefunds.isEmpty()) {
            return List.of();
        }

        List<UUID> txIds = pendingRefunds.stream().map(Transaction::getTransactionId).toList();
        Set<UUID> activeLinkedTxIds = paymentVoucherRepository.findByLinkedRefundTransactionIdIn(txIds).stream()
                .filter(v -> !INACTIVE_VOUCHER_STATUSES.contains(v.getStatus()))
                .map(PaymentVoucher::getLinkedRefundTransactionId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        List<Transaction> eligible = pendingRefunds.stream()
                .filter(t -> !activeLinkedTxIds.contains(t.getTransactionId()))
                .toList();
        if (eligible.isEmpty()) {
            return List.of();
        }

        Set<UUID> orderIds = eligible.stream().map(Transaction::getOrderId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<UUID> customerIds = eligible.stream().map(Transaction::getCustomerId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<UUID> userIds = eligible.stream().map(Transaction::getCreatedBy).filter(Objects::nonNull).collect(Collectors.toSet());

        Map<UUID, Order> orderMap = loadOrderMap(orderIds);
        Map<UUID, Customer> customerMap = loadCustomerMap(customerIds);
        Map<UUID, String> userNameMap = loadUserNameMap(userIds);

        return eligible.stream().map(tx -> {
            Order order = tx.getOrderId() != null ? orderMap.get(tx.getOrderId()) : null;
            Customer customer = tx.getCustomerId() != null ? customerMap.get(tx.getCustomerId()) : null;
            return RefundCandidateResponse.builder()
                    .refundTransactionId(tx.getTransactionId())
                    .transactionCode(tx.getTransactionCode())
                    .orderId(tx.getOrderId())
                    .orderCode(order != null ? order.getOrderCode() : null)
                    .customerId(tx.getCustomerId())
                    .customerCode(customer != null ? customer.getCustomerCode() : null)
                    .customerName(customer != null ? customer.getCustomerName() : null)
                    .customerPhone(customer != null ? customer.getPhone() : null)
                    .invoiceId(tx.getInvoiceId())
                    .amount(tx.getAmount())
                    .paymentMethod(tx.getPaymentMethod())
                    .status(tx.getStatus())
                    .description(tx.getDescription())
                    .transactionDate(tx.getTransactionDate())
                    .createdBy(tx.getCreatedBy())
                    .createdByName(userNameMap.get(tx.getCreatedBy()))
                    .hasActiveVoucher(false)
                    .build();
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentVoucherListItemResponse> findByRefundTransactionId(UUID refundTransactionId) {
        if (refundTransactionId == null) {
            return Optional.empty();
        }
        Optional<PaymentVoucher> voucherOpt = paymentVoucherRepository
                .findFirstByLinkedRefundTransactionIdAndStatusNotIn(refundTransactionId, INACTIVE_VOUCHER_STATUSES);
        if (voucherOpt.isEmpty()) {
            voucherOpt = paymentVoucherRepository.findByLinkedRefundTransactionIdIn(List.of(refundTransactionId))
                    .stream()
                    .max(Comparator.comparing(PaymentVoucher::getCreatedAt,
                            Comparator.nullsLast(Comparator.naturalOrder())));
        }
        return voucherOpt.map(v -> toListItemResponse(v, loadVoucherLookups(List.of(v))));
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentVoucherDetailResponse getVoucherDetail(UUID voucherId) {
        PaymentVoucher voucher = paymentVoucherRepository.findById(voucherId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.VOUCHER_NOT_FOUND));
        return buildDetailResponse(voucher);
    }

    // ── Payment Voucher Lifecycle Mutations ────────────────────────────────────

    @Override
    @Transactional
    public PaymentVoucherDetailResponse createVoucher(CreatePaymentVoucherRequest request) {
        Optional<PaymentVoucher> replay = paymentVoucherRepository.findByIdempotencyKey(request.getIdempotencyKey());
        if (replay.isPresent()) {
            PaymentVoucher existing = replay.get();
            if (!Objects.equals(existing.getVoucherCategory(), request.getVoucherCategory())
                    || !Objects.equals(existing.getCashAccountId(), request.getCashAccountId())
                    || existing.getAmount() == null
                    || existing.getAmount().compareTo(request.getAmount()) != 0
                    || !Objects.equals(existing.getRecipientName(), request.getRecipientName().trim())
                    || !Objects.equals(existing.getReason(), request.getReason().trim())) {
                throw new AppException(PaymentVoucherErrorCode.IDEMPOTENCY_CONFLICT);
            }
            return buildDetailResponse(existing);
        }

        UUID actorId = iamQueryService.getCurrentUserId();
        VoucherValidationContext ctx = validateAndResolveVoucherContext(
                null,
                request.getVoucherCategory(),
                request.getSupplierId(),
                request.getCustomerId(),
                request.getOrderId(),
                request.getLinkedRefundTransactionId(),
                request.getCashAccountId(),
                request.getTargetCashAccountId(),
                request.getPaymentMethod(),
                request.getIsPnlCounted(),
                request.getAmount(),
                request.getPaymentDiscountAmount(),
                request.getSupplierAllocations());

        LocalDate voucherDate = request.getVoucherDate() != null ? request.getVoucherDate() : LocalDate.now();
        boolean submitNow = Boolean.TRUE.equals(request.getSubmitImmediately());
        OffsetDateTime now = OffsetDateTime.now();

        PaymentVoucher voucher = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .idempotencyKey(request.getIdempotencyKey())
                .voucherCode(generateUniqueVoucherCode("DNTT", voucherDate))
                .voucherBook(trimToNull(request.getVoucherBook()) != null
                        ? request.getVoucherBook().trim()
                        : DEFAULT_VOUCHER_BOOK)
                .voucherCategory(request.getVoucherCategory())
                .payeeType(request.getPayeeType())
                .supplierId(ctx.supplierId())
                .customerId(ctx.customerId())
                .orderId(ctx.orderId())
                .linkedRefundTransactionId(request.getLinkedRefundTransactionId())
                .cashAccountId(request.getCashAccountId())
                .targetCashAccountId(ctx.targetCashAccountId())
                .paymentMethod(request.getPaymentMethod())
                .debitAccount(ctx.debitAccount())
                .creditAccount(ctx.creditAccount())
                .isPnlCounted(ctx.isPnlCounted())
                .voucherDate(voucherDate)
                .amount(request.getAmount())
                .paymentDiscountAmount(ctx.effectiveDiscount())
                .recipientName(request.getRecipientName().trim())
                .recipientAddress(trimToNull(request.getRecipientAddress()))
                .recipientBankName(trimToNull(request.getRecipientBankName()))
                .recipientBankAccount(trimToNull(request.getRecipientBankAccount()))
                .reason(request.getReason().trim())
                .attachedDocCount(request.getAttachedDocCount() != null ? request.getAttachedDocCount() : 0)
                .attachedDocRefs(trimToNull(request.getAttachedDocRefs()))
                .status(submitNow ? PaymentVoucherStatus.PENDING_APPROVAL : PaymentVoucherStatus.DRAFT)
                .requiresOwnerApproval(request.getAmount().compareTo(OWNER_APPROVAL_THRESHOLD) > 0)
                .createdBy(actorId)
                .submittedAt(submitNow ? now : null)
                .build();

        PaymentVoucher saved = paymentVoucherRepository.saveAndFlush(voucher);
        persistSupplierAllocations(saved.getVoucherId(), request.getVoucherCategory(), request.getSupplierAllocations(), now);
        return buildDetailResponse(saved);
    }

    @Override
    @Transactional
    public PaymentVoucherDetailResponse updateDraftVoucher(UUID voucherId, UpdatePaymentVoucherRequest request) {
        PaymentVoucher voucher = paymentVoucherRepository.findByIdForUpdate(voucherId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.VOUCHER_NOT_FOUND));

        if (voucher.getStatus() == PaymentVoucherStatus.PAID) {
            throw new AppException(PaymentVoucherErrorCode.PAID_VOUCHER_IMMUTABLE);
        }
        if (voucher.getStatus() != PaymentVoucherStatus.DRAFT) {
            throw new AppException(PaymentVoucherErrorCode.INVALID_VOUCHER_STATUS, voucher.getStatus().name());
        }

        VoucherValidationContext ctx = validateAndResolveVoucherContext(
                voucherId,
                request.getVoucherCategory(),
                request.getSupplierId(),
                request.getCustomerId(),
                request.getOrderId(),
                request.getLinkedRefundTransactionId(),
                request.getCashAccountId(),
                request.getTargetCashAccountId(),
                request.getPaymentMethod(),
                request.getIsPnlCounted(),
                request.getAmount(),
                request.getPaymentDiscountAmount(),
                request.getSupplierAllocations());

        if (trimToNull(request.getVoucherBook()) != null) {
            voucher.setVoucherBook(request.getVoucherBook().trim());
        }
        voucher.setVoucherCategory(request.getVoucherCategory());
        voucher.setPayeeType(request.getPayeeType());
        voucher.setSupplierId(ctx.supplierId());
        voucher.setCustomerId(ctx.customerId());
        voucher.setOrderId(ctx.orderId());
        voucher.setLinkedRefundTransactionId(request.getLinkedRefundTransactionId());
        voucher.setCashAccountId(request.getCashAccountId());
        voucher.setTargetCashAccountId(ctx.targetCashAccountId());
        voucher.setPaymentMethod(request.getPaymentMethod());
        voucher.setDebitAccount(ctx.debitAccount());
        voucher.setCreditAccount(ctx.creditAccount());
        voucher.setIsPnlCounted(ctx.isPnlCounted());
        if (request.getVoucherDate() != null) {
            voucher.setVoucherDate(request.getVoucherDate());
        }
        voucher.setAmount(request.getAmount());
        voucher.setPaymentDiscountAmount(ctx.effectiveDiscount());
        voucher.setRecipientName(request.getRecipientName().trim());
        voucher.setRecipientAddress(trimToNull(request.getRecipientAddress()));
        voucher.setRecipientBankName(trimToNull(request.getRecipientBankName()));
        voucher.setRecipientBankAccount(trimToNull(request.getRecipientBankAccount()));
        voucher.setReason(request.getReason().trim());
        if (request.getAttachedDocCount() != null) {
            voucher.setAttachedDocCount(request.getAttachedDocCount());
        }
        voucher.setAttachedDocRefs(trimToNull(request.getAttachedDocRefs()));
        voucher.setRequiresOwnerApproval(request.getAmount().compareTo(OWNER_APPROVAL_THRESHOLD) > 0);

        List<SupplierPaymentAllocation> existingAllocs = supplierPaymentAllocationRepository
                .findByVoucherIdAndStatus(voucherId, SupplierAllocationStatus.ACTIVE);
        if (!existingAllocs.isEmpty()) {
            supplierPaymentAllocationRepository.deleteAll(existingAllocs);
            supplierPaymentAllocationRepository.flush();
        }
        PaymentVoucher saved = paymentVoucherRepository.saveAndFlush(voucher);
        persistSupplierAllocations(
                voucherId, request.getVoucherCategory(), request.getSupplierAllocations(), OffsetDateTime.now());
        return buildDetailResponse(saved);
    }

    @Override
    @Transactional
    public PaymentVoucherDetailResponse submitVoucher(UUID voucherId) {
        PaymentVoucher voucher = paymentVoucherRepository.findByIdForUpdate(voucherId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.VOUCHER_NOT_FOUND));
        if (voucher.getStatus() != PaymentVoucherStatus.DRAFT) {
            throw new AppException(PaymentVoucherErrorCode.INVALID_VOUCHER_STATUS, voucher.getStatus().name());
        }
        voucher.setStatus(PaymentVoucherStatus.PENDING_APPROVAL);
        voucher.setSubmittedAt(OffsetDateTime.now());
        return buildDetailResponse(paymentVoucherRepository.saveAndFlush(voucher));
    }

    @Override
    @Transactional
    public PaymentVoucherDetailResponse approveVoucher(UUID voucherId) {
        PaymentVoucher voucher = paymentVoucherRepository.findByIdForUpdate(voucherId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.VOUCHER_NOT_FOUND));
        if (voucher.getStatus() != PaymentVoucherStatus.PENDING_APPROVAL) {
            throw new AppException(PaymentVoucherErrorCode.INVALID_VOUCHER_STATUS, voucher.getStatus().name());
        }

        UUID actorId = Objects.requireNonNull(iamQueryService.getCurrentUserId(), "Authenticated actor required");
        boolean isShopOwner = hasRole("SHOP_OWNER");
        boolean requiresOwner = (voucher.getAmount() != null
                && voucher.getAmount().compareTo(OWNER_APPROVAL_THRESHOLD) > 0)
                || Boolean.TRUE.equals(voucher.getRequiresOwnerApproval());

        if (requiresOwner && !isShopOwner) {
            throw new AppException(PaymentVoucherErrorCode.OWNER_APPROVAL_REQUIRED);
        }
        if (actorId.equals(voucher.getCreatedBy()) && !isShopOwner) {
            throw new AppException(PaymentVoucherErrorCode.SELF_APPROVAL_FORBIDDEN);
        }

        voucher.setRequiresOwnerApproval(requiresOwner);
        voucher.setStatus(PaymentVoucherStatus.APPROVED);
        voucher.setApprovedBy(actorId);
        voucher.setApprovedAt(OffsetDateTime.now());
        return buildDetailResponse(paymentVoucherRepository.saveAndFlush(voucher));
    }

    @Override
    @Transactional
    public PaymentVoucherDetailResponse rejectVoucher(UUID voucherId, VoucherActionReasonRequest request) {
        if (request == null || request.getReason() == null || request.getReason().isBlank()) {
            throw new AppException(PaymentVoucherErrorCode.REASON_REQUIRED);
        }
        PaymentVoucher voucher = paymentVoucherRepository.findByIdForUpdate(voucherId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.VOUCHER_NOT_FOUND));
        if (voucher.getStatus() == PaymentVoucherStatus.PAID) {
            throw new AppException(PaymentVoucherErrorCode.PAID_VOUCHER_IMMUTABLE);
        }
        if (voucher.getStatus() != PaymentVoucherStatus.PENDING_APPROVAL
                && voucher.getStatus() != PaymentVoucherStatus.APPROVED) {
            throw new AppException(PaymentVoucherErrorCode.INVALID_VOUCHER_STATUS, voucher.getStatus().name());
        }

        UUID actorId = Objects.requireNonNull(iamQueryService.getCurrentUserId(), "Authenticated actor required");
        OffsetDateTime now = OffsetDateTime.now();

        List<SupplierPaymentAllocation> activeAllocs = supplierPaymentAllocationRepository
                .findByVoucherIdAndStatus(voucherId, SupplierAllocationStatus.ACTIVE);
        if (!activeAllocs.isEmpty()) {
            for (SupplierPaymentAllocation alloc : activeAllocs) {
                alloc.setStatus(SupplierAllocationStatus.REVERSED);
                alloc.setReversedAt(now);
            }
            supplierPaymentAllocationRepository.saveAll(activeAllocs);
        }

        voucher.setStatus(PaymentVoucherStatus.REJECTED);
        voucher.setRejectionReason(request.getReason().trim());
        voucher.setRejectedBy(actorId);
        voucher.setRejectedAt(now);
        return buildDetailResponse(paymentVoucherRepository.saveAndFlush(voucher));
    }

    @Override
    @Transactional
    public PaymentVoucherDetailResponse confirmPaid(UUID voucherId, ConfirmVoucherPaidRequest request) {
        PaymentVoucher voucher = paymentVoucherRepository.findByIdForUpdate(voucherId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.VOUCHER_NOT_FOUND));
        if (voucher.getStatus() != PaymentVoucherStatus.APPROVED) {
            throw new AppException(PaymentVoucherErrorCode.INVALID_VOUCHER_STATUS, voucher.getStatus().name());
        }

        UUID actorId = Objects.requireNonNull(iamQueryService.getCurrentUserId(), "Authenticated actor required");
        BigDecimal amount = nonNullZero(voucher.getAmount());

        CashAccount cashAccount;
        CashAccount targetAccount = null;
        if (voucher.getVoucherCategory() == PaymentVoucherCategory.INTERNAL_TRANSFER) {
            if (voucher.getTargetCashAccountId() == null
                    || voucher.getTargetCashAccountId().equals(voucher.getCashAccountId())) {
                throw new AppException(PaymentVoucherErrorCode.INTERNAL_TRANSFER_TARGET_INVALID);
            }
            if (voucher.getCashAccountId().compareTo(voucher.getTargetCashAccountId()) <= 0) {
                cashAccount = lockActiveCashAccount(voucher.getCashAccountId());
                targetAccount = lockActiveCashAccount(voucher.getTargetCashAccountId());
            } else {
                targetAccount = lockActiveCashAccount(voucher.getTargetCashAccountId());
                cashAccount = lockActiveCashAccount(voucher.getCashAccountId());
            }
        } else {
            cashAccount = lockActiveCashAccount(voucher.getCashAccountId());
        }

        BigDecimal currentBalance = nonNullZero(cashAccount.getCurrentBalance());
        if (currentBalance.compareTo(amount) < 0) {
            throw new AppException(PaymentVoucherErrorCode.INSUFFICIENT_CASH_BALANCE);
        }

        cashAccount.setCurrentBalance(currentBalance.subtract(amount));
        cashAccountRepository.save(cashAccount);

        if (targetAccount != null) {
            targetAccount.setCurrentBalance(nonNullZero(targetAccount.getCurrentBalance()).add(amount));
            cashAccountRepository.save(targetAccount);
        }

        LocalDate paidDate = (request != null && request.getPaidDate() != null)
                ? request.getPaidDate()
                : (voucher.getVoucherDate() != null ? voucher.getVoucherDate() : LocalDate.now());
        if (request != null && request.getPaidDate() != null) {
            voucher.setVoucherDate(request.getPaidDate());
        }
        if (request != null && trimToNull(request.getBankReferenceNo()) != null) {
            voucher.setBankReferenceNo(request.getBankReferenceNo().trim());
        }
        if (voucher.getVoucherCode() == null || voucher.getVoucherCode().startsWith("DNTT-")) {
            voucher.setVoucherCode(generateUniqueVoucherCode("PC", paidDate));
        }

        if (voucher.getVoucherCategory() == PaymentVoucherCategory.SUPPLIER_PAYMENT) {
            List<SupplierPaymentAllocation> allocations = supplierPaymentAllocationRepository
                    .findByVoucherIdAndStatus(voucherId, SupplierAllocationStatus.ACTIVE).stream()
                    .sorted(Comparator.comparing(SupplierPaymentAllocation::getSupplierInvoiceId))
                    .toList();
            for (SupplierPaymentAllocation alloc : allocations) {
                SupplierInvoice invoice = supplierInvoiceRepository.findByIdForUpdate(alloc.getSupplierInvoiceId())
                        .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_NOT_FOUND));
                validateInvoicePayable(invoice, voucher.getSupplierId());
                BigDecimal settlement = nonNullZero(alloc.getAllocatedAmount())
                        .add(nonNullZero(alloc.getDiscountAmount()));
                BigDecimal newPaid = nonNullZero(invoice.getPaidAmount()).add(settlement);
                BigDecimal total = nonNullZero(invoice.getTotalAmount());
                if (newPaid.compareTo(total) > 0) {
                    throw new AppException(AccountsPayableErrorCode.ALLOCATION_EXCEEDS_REMAINING_DEBT);
                }
                invoice.setPaidAmount(newPaid);
                invoice.setPaymentStatus(newPaid.compareTo(total) >= 0
                        ? SupplierInvoicePaymentStatus.PAID
                        : SupplierInvoicePaymentStatus.PARTIALLY_PAID);
                supplierInvoiceRepository.save(invoice);
            }
        }

        if (voucher.getVoucherCategory() == PaymentVoucherCategory.CUSTOMER_REFUND
                && voucher.getLinkedRefundTransactionId() != null) {
            paymentSettlementService.confirmCustomerRefundPaid(
                    voucher.getLinkedRefundTransactionId(), actorId, voucher.getVoucherCode());
        }

        voucher.setStatus(PaymentVoucherStatus.PAID);
        voucher.setPaidBy(actorId);
        voucher.setPaidAt(OffsetDateTime.now());
        return buildDetailResponse(paymentVoucherRepository.saveAndFlush(voucher));
    }

    @Override
    @Transactional
    public PaymentVoucherDetailResponse voidVoucher(UUID voucherId, VoucherActionReasonRequest request) {
        if (request == null || request.getReason() == null || request.getReason().isBlank()) {
            throw new AppException(PaymentVoucherErrorCode.REASON_REQUIRED);
        }
        PaymentVoucher voucher = paymentVoucherRepository.findByIdForUpdate(voucherId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.VOUCHER_NOT_FOUND));
        if (voucher.getStatus() != PaymentVoucherStatus.PAID) {
            throw new AppException(PaymentVoucherErrorCode.INVALID_VOUCHER_STATUS, voucher.getStatus().name());
        }

        UUID actorId = Objects.requireNonNull(iamQueryService.getCurrentUserId(), "Authenticated actor required");
        OffsetDateTime now = OffsetDateTime.now();
        BigDecimal amount = nonNullZero(voucher.getAmount());

        CashAccount cashAccount;
        CashAccount targetAccount = null;
        if (voucher.getVoucherCategory() == PaymentVoucherCategory.INTERNAL_TRANSFER
                && voucher.getTargetCashAccountId() != null) {
            if (voucher.getCashAccountId().compareTo(voucher.getTargetCashAccountId()) <= 0) {
                cashAccount = cashAccountRepository.findByIdForUpdate(voucher.getCashAccountId())
                        .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
                targetAccount = cashAccountRepository.findByIdForUpdate(voucher.getTargetCashAccountId())
                        .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
            } else {
                targetAccount = cashAccountRepository.findByIdForUpdate(voucher.getTargetCashAccountId())
                        .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
                cashAccount = cashAccountRepository.findByIdForUpdate(voucher.getCashAccountId())
                        .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
            }
            BigDecimal targetBalance = nonNullZero(targetAccount.getCurrentBalance());
            if (targetBalance.compareTo(amount) < 0) {
                throw new AppException(PaymentVoucherErrorCode.INSUFFICIENT_CASH_BALANCE);
            }
            targetAccount.setCurrentBalance(targetBalance.subtract(amount));
            cashAccountRepository.save(targetAccount);
        } else {
            cashAccount = cashAccountRepository.findByIdForUpdate(voucher.getCashAccountId())
                    .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
        }

        cashAccount.setCurrentBalance(nonNullZero(cashAccount.getCurrentBalance()).add(amount));
        cashAccountRepository.save(cashAccount);

        if (voucher.getVoucherCategory() == PaymentVoucherCategory.SUPPLIER_PAYMENT) {
            List<SupplierPaymentAllocation> allocations = supplierPaymentAllocationRepository
                    .findByVoucherIdAndStatus(voucherId, SupplierAllocationStatus.ACTIVE).stream()
                    .sorted(Comparator.comparing(SupplierPaymentAllocation::getSupplierInvoiceId))
                    .toList();
            for (SupplierPaymentAllocation alloc : allocations) {
                SupplierInvoice invoice = supplierInvoiceRepository.findByIdForUpdate(alloc.getSupplierInvoiceId())
                        .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_NOT_FOUND));
                BigDecimal settlement = nonNullZero(alloc.getAllocatedAmount())
                        .add(nonNullZero(alloc.getDiscountAmount()));
                BigDecimal newPaid = nonNullZero(invoice.getPaidAmount()).subtract(settlement).max(BigDecimal.ZERO);
                BigDecimal total = nonNullZero(invoice.getTotalAmount());
                invoice.setPaidAmount(newPaid);
                if (newPaid.signum() == 0) {
                    invoice.setPaymentStatus(SupplierInvoicePaymentStatus.UNPAID);
                } else if (newPaid.compareTo(total) < 0) {
                    invoice.setPaymentStatus(SupplierInvoicePaymentStatus.PARTIALLY_PAID);
                } else {
                    invoice.setPaymentStatus(SupplierInvoicePaymentStatus.PAID);
                }
                supplierInvoiceRepository.save(invoice);

                alloc.setStatus(SupplierAllocationStatus.REVERSED);
                alloc.setReversedAt(now);
            }
            if (!allocations.isEmpty()) {
                supplierPaymentAllocationRepository.saveAll(allocations);
            }
        }

        if (voucher.getVoucherCategory() == PaymentVoucherCategory.CUSTOMER_REFUND
                && voucher.getLinkedRefundTransactionId() != null) {
            paymentSettlementService.reverseCustomerRefundPaid(
                    voucher.getLinkedRefundTransactionId(), request.getReason().trim());
        }

        voucher.setStatus(PaymentVoucherStatus.VOIDED);
        voucher.setVoidReason(request.getReason().trim());
        voucher.setVoidedBy(actorId);
        voucher.setVoidedAt(now);
        return buildDetailResponse(paymentVoucherRepository.saveAndFlush(voucher));
    }

    // ── Internal Validation & Accounting Helpers ───────────────────────────────

    private VoucherValidationContext validateAndResolveVoucherContext(
            UUID currentVoucherId,
            PaymentVoucherCategory category,
            UUID supplierId,
            UUID customerId,
            UUID orderId,
            UUID linkedRefundTransactionId,
            UUID cashAccountId,
            UUID targetCashAccountId,
            VoucherPaymentMethod paymentMethod,
            Boolean requestedPnlCounted,
            BigDecimal amount,
            BigDecimal requestedDiscount,
            List<VoucherSupplierAllocationItemRequest> supplierAllocations) {

        CashAccount sourceAccount = cashAccountRepository.findById(cashAccountId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
        if (sourceAccount.getStatus() != CashAccountStatus.ACTIVE) {
            throw new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_INACTIVE);
        }

        String creditAccount = paymentMethod == VoucherPaymentMethod.CASH ? "111" : "112";
        String debitAccount;
        boolean isPnlCounted;
        UUID resolvedSupplierId = supplierId;
        UUID resolvedCustomerId = customerId;
        UUID resolvedOrderId = orderId;
        UUID resolvedTargetAccountId = null;
        BigDecimal effectiveDiscount = nonNullZero(requestedDiscount);

        switch (category) {
            case SUPPLIER_PAYMENT -> {
                debitAccount = "331";
                isPnlCounted = false;
                if (resolvedSupplierId != null && !supplierRepository.existsById(resolvedSupplierId)) {
                    throw new AppException(AccountsPayableErrorCode.SUPPLIER_NOT_FOUND);
                }
                if (supplierAllocations != null && !supplierAllocations.isEmpty()) {
                    Set<UUID> seenInvoiceIds = new HashSet<>();
                    BigDecimal totalAllocated = BigDecimal.ZERO;
                    BigDecimal totalLineDiscount = BigDecimal.ZERO;
                    for (VoucherSupplierAllocationItemRequest item : supplierAllocations) {
                        if (!seenInvoiceIds.add(item.getSupplierInvoiceId())) {
                            throw new AppException(
                                    PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                                    "Trùng hóa đơn nhà cung cấp trong danh sách phân bổ");
                        }
                        SupplierInvoice invoice = supplierInvoiceRepository.findById(item.getSupplierInvoiceId())
                                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_NOT_FOUND));
                        if (resolvedSupplierId == null) {
                            resolvedSupplierId = invoice.getSupplierId();
                        }
                        validateInvoicePayable(invoice, resolvedSupplierId);

                        BigDecimal itemAllocated = nonNullZero(item.getAllocatedAmount());
                        BigDecimal itemDiscount = nonNullZero(item.getDiscountAmount());
                        BigDecimal settlement = itemAllocated.add(itemDiscount);
                        if (settlement.compareTo(invoice.getRemainingAmount()) > 0) {
                            throw new AppException(AccountsPayableErrorCode.ALLOCATION_EXCEEDS_REMAINING_DEBT);
                        }
                        totalAllocated = totalAllocated.add(itemAllocated);
                        totalLineDiscount = totalLineDiscount.add(itemDiscount);
                    }
                    if (totalAllocated.compareTo(amount) > 0) {
                        throw new AppException(
                                PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                                "Tổng tiền phân bổ hóa đơn vượt quá số tiền phiếu chi");
                    }
                    if (requestedDiscount == null) {
                        effectiveDiscount = totalLineDiscount;
                    } else if (totalLineDiscount.compareTo(requestedDiscount) > 0) {
                        throw new AppException(
                                PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                                "Tổng chiết khấu phân bổ vượt quá chiết khấu thanh toán trên phiếu chi");
                    }
                }
            }
            case CUSTOMER_REFUND -> {
                debitAccount = "131";
                isPnlCounted = false;
                if (linkedRefundTransactionId == null) {
                    throw new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE);
                }
                Transaction refundTx = transactionRepository.findById(linkedRefundTransactionId)
                        .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE));
                if (!"EXPENSE".equalsIgnoreCase(refundTx.getTransactionType())
                        || !"CUSTOMER_REFUND".equalsIgnoreCase(refundTx.getCategory())
                        || !"PENDING".equalsIgnoreCase(refundTx.getStatus())) {
                    throw new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE);
                }
                if (refundTx.getAmount() == null || amount.compareTo(refundTx.getAmount()) != 0) {
                    throw new AppException(PaymentVoucherErrorCode.REFUND_AMOUNT_MISMATCH);
                }
                Optional<PaymentVoucher> existingLinked = paymentVoucherRepository
                        .findFirstByLinkedRefundTransactionIdAndStatusNotIn(
                                linkedRefundTransactionId, INACTIVE_VOUCHER_STATUSES);
                if (existingLinked.isPresent() && !existingLinked.get().getVoucherId().equals(currentVoucherId)) {
                    throw new AppException(PaymentVoucherErrorCode.REFUND_VOUCHER_ALREADY_CREATED);
                }
                if (resolvedCustomerId == null) {
                    resolvedCustomerId = refundTx.getCustomerId();
                }
                if (resolvedOrderId == null) {
                    resolvedOrderId = refundTx.getOrderId();
                }
            }
            case INTERNAL_TRANSFER -> {
                if (targetCashAccountId == null || targetCashAccountId.equals(cashAccountId)) {
                    throw new AppException(PaymentVoucherErrorCode.INTERNAL_TRANSFER_TARGET_INVALID);
                }
                CashAccount targetAccount = cashAccountRepository.findById(targetCashAccountId)
                        .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
                if (targetAccount.getStatus() != CashAccountStatus.ACTIVE) {
                    throw new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_INACTIVE);
                }
                resolvedTargetAccountId = targetCashAccountId;
                debitAccount = targetAccount.getAccountType() == CashAccountType.CASH ? "111" : "112";
                isPnlCounted = false;
            }
            case OPERATING_EXPENSE -> {
                debitAccount = "642";
                isPnlCounted = requestedPnlCounted != null ? requestedPnlCounted : true;
            }
            case FREIGHT_LANDED_COST -> {
                debitAccount = "641";
                isPnlCounted = requestedPnlCounted != null ? requestedPnlCounted : true;
            }
            case PETTY_CASH -> {
                debitAccount = "642";
                isPnlCounted = requestedPnlCounted != null ? requestedPnlCounted : true;
            }
            default -> throw new AppException(PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION, category.name());
        }

        return new VoucherValidationContext(
                debitAccount, creditAccount, isPnlCounted,
                resolvedSupplierId, resolvedCustomerId, resolvedOrderId,
                resolvedTargetAccountId, effectiveDiscount);
    }

    private CashAccount lockActiveCashAccount(UUID cashAccountId) {
        CashAccount account = cashAccountRepository.findByIdForUpdate(cashAccountId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
        if (account.getStatus() != CashAccountStatus.ACTIVE) {
            throw new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_INACTIVE);
        }
        return account;
    }

    private void validateInvoicePayable(SupplierInvoice invoice, UUID supplierId) {
        if (invoice.getStatus() != SupplierInvoiceStatus.CONFIRMED
                || invoice.getPaymentStatus() == SupplierInvoicePaymentStatus.PAID) {
            throw new AppException(AccountsPayableErrorCode.INVOICE_ALREADY_PAID_OR_VOIDED);
        }
        if (supplierId != null && !supplierId.equals(invoice.getSupplierId())) {
            throw new AppException(
                    PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                    "Hóa đơn " + invoice.getSystemInvoiceCode() + " không thuộc nhà cung cấp đã chọn");
        }
        if ((invoice.getMatchingStatus() == ThreeWayMatchStatus.MISMATCHED
                || invoice.getMatchingStatus() == ThreeWayMatchStatus.PENDING_REVIEW)
                && !Boolean.TRUE.equals(invoice.getDiscrepancyApproved())) {
            throw new AppException(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH);
        }
    }

    private void persistSupplierAllocations(
            UUID voucherId,
            PaymentVoucherCategory category,
            List<VoucherSupplierAllocationItemRequest> items,
            OffsetDateTime now) {
        if (category != PaymentVoucherCategory.SUPPLIER_PAYMENT || items == null || items.isEmpty()) {
            return;
        }
        List<SupplierPaymentAllocation> rows = items.stream()
                .map(item -> SupplierPaymentAllocation.builder()
                        .allocationId(UUID.randomUUID())
                        .voucherId(voucherId)
                        .supplierInvoiceId(item.getSupplierInvoiceId())
                        .allocatedAmount(item.getAllocatedAmount())
                        .discountAmount(nonNullZero(item.getDiscountAmount()))
                        .status(SupplierAllocationStatus.ACTIVE)
                        .createdAt(now)
                        .build())
                .toList();
        supplierPaymentAllocationRepository.saveAllAndFlush(rows);
    }

    private void clearDefaultForType(CashAccountType accountType, UUID exceptId) {
        List<CashAccount> accounts = cashAccountRepository.findAllByOrderByAccountTypeAscIsDefaultDescAccountCodeAsc();
        for (CashAccount acc : accounts) {
            if (acc.getAccountType() == accountType
                    && Boolean.TRUE.equals(acc.getIsDefault())
                    && !Objects.equals(acc.getCashAccountId(), exceptId)) {
                acc.setIsDefault(false);
                cashAccountRepository.save(acc);
            }
        }
    }

    private String generateUniqueVoucherCode(String prefix, LocalDate date) {
        String ym = (date != null ? date : LocalDate.now()).format(CODE_MONTH_FORMAT);
        long seq = paymentVoucherRepository.count() + 1;
        for (int attempt = 0; attempt < 500; attempt++) {
            String candidate = String.format("%s-%s-%04d", prefix, ym, seq + attempt);
            if (!paymentVoucherRepository.existsByVoucherCode(candidate)) {
                return candidate;
            }
        }
        return prefix + "-" + ym + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private boolean hasRole(String roleName) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        String target = "ROLE_" + roleName;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(target::equalsIgnoreCase);
    }

    // ── Response Mapping Helpers ───────────────────────────────────────────────

    private CashAccountResponse toCashAccountResponse(CashAccount account) {
        BigDecimal current = nonNullZero(account.getCurrentBalance());
        BigDecimal minAlert = nonNullZero(account.getMinAlertBalance());
        return CashAccountResponse.builder()
                .cashAccountId(account.getCashAccountId())
                .accountCode(account.getAccountCode())
                .accountName(account.getAccountName())
                .accountType(account.getAccountType())
                .bankName(account.getBankName())
                .bankBranch(account.getBankBranch())
                .bankAccountNo(account.getBankAccountNo())
                .accountHolder(account.getAccountHolder())
                .openingBalance(nonNullZero(account.getOpeningBalance()))
                .currentBalance(current)
                .minAlertBalance(minAlert)
                .lowBalanceAlert(current.compareTo(minAlert) <= 0)
                .isDefault(account.getIsDefault())
                .status(account.getStatus())
                .note(account.getNote())
                .createdAt(account.getCreatedAt())
                .updatedAt(account.getUpdatedAt())
                .build();
    }

    private PaymentVoucherListItemResponse toListItemResponse(PaymentVoucher v, VoucherLookupBundle lookups) {
        Supplier supplier = v.getSupplierId() != null ? lookups.suppliers().get(v.getSupplierId()) : null;
        Customer customer = v.getCustomerId() != null ? lookups.customers().get(v.getCustomerId()) : null;
        Order order = v.getOrderId() != null ? lookups.orders().get(v.getOrderId()) : null;
        CashAccount cashAccount = v.getCashAccountId() != null ? lookups.cashAccounts().get(v.getCashAccountId()) : null;
        CashAccount targetAccount = v.getTargetCashAccountId() != null
                ? lookups.cashAccounts().get(v.getTargetCashAccountId())
                : null;

        return PaymentVoucherListItemResponse.builder()
                .voucherId(v.getVoucherId())
                .voucherCode(v.getVoucherCode())
                .voucherBook(v.getVoucherBook())
                .voucherCategory(v.getVoucherCategory())
                .payeeType(v.getPayeeType())
                .supplierId(v.getSupplierId())
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .customerId(v.getCustomerId())
                .customerName(customer != null ? customer.getCustomerName() : null)
                .orderId(v.getOrderId())
                .orderCode(order != null ? order.getOrderCode() : null)
                .linkedRefundTransactionId(v.getLinkedRefundTransactionId())
                .cashAccountId(v.getCashAccountId())
                .cashAccountCode(cashAccount != null ? cashAccount.getAccountCode() : null)
                .cashAccountName(cashAccount != null ? cashAccount.getAccountName() : null)
                .targetCashAccountId(v.getTargetCashAccountId())
                .targetCashAccountName(targetAccount != null ? targetAccount.getAccountName() : null)
                .paymentMethod(v.getPaymentMethod())
                .debitAccount(v.getDebitAccount())
                .creditAccount(v.getCreditAccount())
                .isPnlCounted(v.getIsPnlCounted())
                .voucherDate(v.getVoucherDate())
                .amount(v.getAmount())
                .paymentDiscountAmount(v.getPaymentDiscountAmount())
                .recipientName(v.getRecipientName())
                .reason(v.getReason())
                .status(v.getStatus())
                .requiresOwnerApproval(v.getRequiresOwnerApproval())
                .officialFormType(resolvePrimaryFormCode(v))
                .createdBy(v.getCreatedBy())
                .createdByName(lookups.userNames().get(v.getCreatedBy()))
                .approvedBy(v.getApprovedBy())
                .approvedByName(v.getApprovedBy() != null ? lookups.userNames().get(v.getApprovedBy()) : null)
                .approvedAt(v.getApprovedAt())
                .paidBy(v.getPaidBy())
                .paidByName(v.getPaidBy() != null ? lookups.userNames().get(v.getPaidBy()) : null)
                .paidAt(v.getPaidAt())
                .createdAt(v.getCreatedAt())
                .build();
    }

    private PaymentVoucherDetailResponse buildDetailResponse(PaymentVoucher v) {
        VoucherLookupBundle lookups = loadVoucherLookups(List.of(v));
        Supplier supplier = v.getSupplierId() != null ? lookups.suppliers().get(v.getSupplierId()) : null;
        Customer customer = v.getCustomerId() != null ? lookups.customers().get(v.getCustomerId()) : null;
        Order order = v.getOrderId() != null ? lookups.orders().get(v.getOrderId()) : null;
        CashAccount cashAccount = v.getCashAccountId() != null ? lookups.cashAccounts().get(v.getCashAccountId()) : null;
        CashAccount targetAccount = v.getTargetCashAccountId() != null
                ? lookups.cashAccounts().get(v.getTargetCashAccountId())
                : null;

        List<SupplierPaymentAllocation> allocations = supplierPaymentAllocationRepository
                .findByVoucherIdAndStatus(v.getVoucherId(), SupplierAllocationStatus.ACTIVE);
        if (allocations.isEmpty() && v.getStatus() == PaymentVoucherStatus.VOIDED) {
            allocations = supplierPaymentAllocationRepository
                    .findByVoucherIdAndStatus(v.getVoucherId(), SupplierAllocationStatus.REVERSED);
        }
        List<VoucherAllocationLineResponse> allocationLines = mapAllocationLines(allocations);

        String amountInWords = VietnameseMoneyTextUtils.toVietnameseWords(v.getAmount());
        String primaryFormCode = resolvePrimaryFormCode(v);
        String primaryFormTitle = switch (primaryFormCode) {
            case "02-TT" -> "Phiếu chi";
            case "UNC" -> "Ủy nhiệm chi";
            default -> "Giấy đề nghị thanh toán";
        };
        List<String> availableForms = v.getPaymentMethod() == VoucherPaymentMethod.CASH
                ? List.of("05-TT", "02-TT")
                : List.of("05-TT", "UNC");

        OfficialFormMetadata formMetadata = OfficialFormMetadata.builder()
                .primaryFormCode(primaryFormCode)
                .primaryFormTitle(primaryFormTitle)
                .availableForms(availableForms)
                .circularReference(CIRCULAR_REFERENCE)
                .accountingEntry("Nợ TK " + v.getDebitAccount() + " / Có TK " + v.getCreditAccount())
                .amountInWords(amountInWords)
                .receivedConfirmationText("Đã nhận đủ số tiền (viết bằng chữ): " + amountInWords)
                .payerCompanyName(PAYER_COMPANY_NAME)
                .payerBankName(cashAccount != null ? cashAccount.getBankName() : null)
                .payerBankAccount(cashAccount != null ? cashAccount.getBankAccountNo() : null)
                .payerAccountHolder(cashAccount != null ? cashAccount.getAccountHolder() : null)
                .build();

        return PaymentVoucherDetailResponse.builder()
                .voucherId(v.getVoucherId())
                .idempotencyKey(v.getIdempotencyKey())
                .voucherCode(v.getVoucherCode())
                .voucherBook(v.getVoucherBook())
                .voucherCategory(v.getVoucherCategory())
                .payeeType(v.getPayeeType())
                .supplierId(v.getSupplierId())
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .customerId(v.getCustomerId())
                .customerCode(customer != null ? customer.getCustomerCode() : null)
                .customerName(customer != null ? customer.getCustomerName() : null)
                .orderId(v.getOrderId())
                .orderCode(order != null ? order.getOrderCode() : null)
                .linkedRefundTransactionId(v.getLinkedRefundTransactionId())
                .cashAccountId(v.getCashAccountId())
                .cashAccountCode(cashAccount != null ? cashAccount.getAccountCode() : null)
                .cashAccountName(cashAccount != null ? cashAccount.getAccountName() : null)
                .cashAccountBankName(cashAccount != null ? cashAccount.getBankName() : null)
                .cashAccountBankNo(cashAccount != null ? cashAccount.getBankAccountNo() : null)
                .cashAccountHolder(cashAccount != null ? cashAccount.getAccountHolder() : null)
                .targetCashAccountId(v.getTargetCashAccountId())
                .targetCashAccountCode(targetAccount != null ? targetAccount.getAccountCode() : null)
                .targetCashAccountName(targetAccount != null ? targetAccount.getAccountName() : null)
                .paymentMethod(v.getPaymentMethod())
                .debitAccount(v.getDebitAccount())
                .creditAccount(v.getCreditAccount())
                .isPnlCounted(v.getIsPnlCounted())
                .voucherDate(v.getVoucherDate())
                .amount(v.getAmount())
                .paymentDiscountAmount(v.getPaymentDiscountAmount())
                .amountInWords(amountInWords)
                .recipientName(v.getRecipientName())
                .recipientAddress(v.getRecipientAddress())
                .recipientBankName(v.getRecipientBankName())
                .recipientBankAccount(v.getRecipientBankAccount())
                .reason(v.getReason())
                .attachedDocCount(v.getAttachedDocCount())
                .attachedDocRefs(v.getAttachedDocRefs())
                .bankReferenceNo(v.getBankReferenceNo())
                .status(v.getStatus())
                .requiresOwnerApproval(v.getRequiresOwnerApproval())
                .rejectionReason(v.getRejectionReason())
                .voidReason(v.getVoidReason())
                .createdBy(v.getCreatedBy())
                .createdByName(lookups.userNames().get(v.getCreatedBy()))
                .submittedAt(v.getSubmittedAt())
                .approvedBy(v.getApprovedBy())
                .approvedByName(v.getApprovedBy() != null ? lookups.userNames().get(v.getApprovedBy()) : null)
                .approvedAt(v.getApprovedAt())
                .rejectedBy(v.getRejectedBy())
                .rejectedByName(v.getRejectedBy() != null ? lookups.userNames().get(v.getRejectedBy()) : null)
                .rejectedAt(v.getRejectedAt())
                .paidBy(v.getPaidBy())
                .paidByName(v.getPaidBy() != null ? lookups.userNames().get(v.getPaidBy()) : null)
                .paidAt(v.getPaidAt())
                .voidedBy(v.getVoidedBy())
                .voidedByName(v.getVoidedBy() != null ? lookups.userNames().get(v.getVoidedBy()) : null)
                .voidedAt(v.getVoidedAt())
                .createdAt(v.getCreatedAt())
                .updatedAt(v.getUpdatedAt())
                .officialForm(formMetadata)
                .supplierAllocations(allocationLines)
                .build();
    }

    private List<VoucherAllocationLineResponse> mapAllocationLines(List<SupplierPaymentAllocation> allocations) {
        if (allocations == null || allocations.isEmpty()) {
            return List.of();
        }
        Set<UUID> invoiceIds = allocations.stream()
                .map(SupplierPaymentAllocation::getSupplierInvoiceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, SupplierInvoice> invoiceMap = invoiceIds.isEmpty()
                ? Map.of()
                : supplierInvoiceRepository.findAllById(invoiceIds).stream()
                        .collect(Collectors.toMap(SupplierInvoice::getSupplierInvoiceId, Function.identity()));

        return allocations.stream().map(alloc -> {
            SupplierInvoice inv = invoiceMap.get(alloc.getSupplierInvoiceId());
            return VoucherAllocationLineResponse.builder()
                    .allocationId(alloc.getAllocationId())
                    .supplierInvoiceId(alloc.getSupplierInvoiceId())
                    .systemInvoiceCode(inv != null ? inv.getSystemInvoiceCode() : null)
                    .supplierInvoiceNo(inv != null ? inv.getSupplierInvoiceNo() : null)
                    .invoiceDate(inv != null ? inv.getInvoiceDate() : null)
                    .dueDate(inv != null ? inv.getDueDate() : null)
                    .invoiceTotalAmount(inv != null ? inv.getTotalAmount() : null)
                    .allocatedAmount(alloc.getAllocatedAmount())
                    .discountAmount(alloc.getDiscountAmount())
                    .status(alloc.getStatus())
                    .createdAt(alloc.getCreatedAt())
                    .reversedAt(alloc.getReversedAt())
                    .build();
        }).toList();
    }

    private VoucherLookupBundle loadVoucherLookups(List<PaymentVoucher> vouchers) {
        if (vouchers == null || vouchers.isEmpty()) {
            return new VoucherLookupBundle(Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        }
        Set<UUID> supplierIds = new HashSet<>();
        Set<UUID> customerIds = new HashSet<>();
        Set<UUID> orderIds = new HashSet<>();
        Set<UUID> cashAccountIds = new HashSet<>();
        Set<UUID> userIds = new HashSet<>();

        for (PaymentVoucher v : vouchers) {
            if (v.getSupplierId() != null) supplierIds.add(v.getSupplierId());
            if (v.getCustomerId() != null) customerIds.add(v.getCustomerId());
            if (v.getOrderId() != null) orderIds.add(v.getOrderId());
            if (v.getCashAccountId() != null) cashAccountIds.add(v.getCashAccountId());
            if (v.getTargetCashAccountId() != null) cashAccountIds.add(v.getTargetCashAccountId());
            if (v.getCreatedBy() != null) userIds.add(v.getCreatedBy());
            if (v.getApprovedBy() != null) userIds.add(v.getApprovedBy());
            if (v.getRejectedBy() != null) userIds.add(v.getRejectedBy());
            if (v.getPaidBy() != null) userIds.add(v.getPaidBy());
            if (v.getVoidedBy() != null) userIds.add(v.getVoidedBy());
        }

        Map<UUID, Supplier> suppliers = supplierIds.isEmpty()
                ? Map.of()
                : supplierRepository.findAllById(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity()));
        Map<UUID, Customer> customers = loadCustomerMap(customerIds);
        Map<UUID, Order> orders = loadOrderMap(orderIds);
        Map<UUID, CashAccount> cashAccounts = cashAccountIds.isEmpty()
                ? Map.of()
                : cashAccountRepository.findAllById(cashAccountIds).stream()
                        .collect(Collectors.toMap(CashAccount::getCashAccountId, Function.identity()));
        Map<UUID, String> userNames = loadUserNameMap(userIds);

        return new VoucherLookupBundle(suppliers, customers, orders, cashAccounts, userNames);
    }

    private Map<UUID, Customer> loadCustomerMap(Collection<UUID> customerIds) {
        if (customerIds == null || customerIds.isEmpty()) {
            return Map.of();
        }
        return customerRepository.findAllById(customerIds).stream()
                .collect(Collectors.toMap(Customer::getCustomerId, Function.identity()));
    }

    private Map<UUID, Order> loadOrderMap(Collection<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        return orderRepository.findAllById(orderIds).stream()
                .collect(Collectors.toMap(Order::getOrderId, Function.identity()));
    }

    private Map<UUID, String> loadUserNameMap(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        for (UUID uid : userIds) {
            if (uid == null) continue;
            try {
                UserSummaryDto user = iamQueryService.getUserById(uid);
                if (user != null) {
                    String display = user.fullName() != null && !user.fullName().isBlank()
                            ? user.fullName()
                            : user.username();
                    names.put(uid, display);
                }
            } catch (Exception ignored) {
                // Best-effort name resolution so deleted/stubbed users do not break reads
            }
        }
        return names;
    }

    private static String resolvePrimaryFormCode(PaymentVoucher v) {
        if (v.getStatus() == PaymentVoucherStatus.APPROVED
                || v.getStatus() == PaymentVoucherStatus.PAID
                || v.getStatus() == PaymentVoucherStatus.VOIDED) {
            return v.getPaymentMethod() == VoucherPaymentMethod.CASH ? "02-TT" : "UNC";
        }
        return "05-TT";
    }

    private static BigDecimal sumVoucherAmounts(List<PaymentVoucher> vouchers) {
        return vouchers.stream()
                .map(PaymentVoucher::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static LocalDate toVietnamDate(OffsetDateTime odt) {
        if (odt == null) {
            return LocalDate.now(VIETNAM_ZONE);
        }
        return odt.atZoneSameInstant(VIETNAM_ZONE).toLocalDate();
    }

    private static BigDecimal nonNullZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private record VoucherValidationContext(
            String debitAccount,
            String creditAccount,
            boolean isPnlCounted,
            UUID supplierId,
            UUID customerId,
            UUID orderId,
            UUID targetCashAccountId,
            BigDecimal effectiveDiscount) {}

    private record VoucherLookupBundle(
            Map<UUID, Supplier> suppliers,
            Map<UUID, Customer> customers,
            Map<UUID, Order> orders,
            Map<UUID, CashAccount> cashAccounts,
            Map<UUID, String> userNames) {}
}
