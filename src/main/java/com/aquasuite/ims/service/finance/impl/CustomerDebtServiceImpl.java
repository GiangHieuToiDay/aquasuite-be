package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.service.audit.AuditLogService;
import com.aquasuite.ims.dto.audit.response.AuditLogResponse;
import com.aquasuite.ims.service.crm.CustomerService;
import com.aquasuite.ims.dto.crm.response.CustomerDebtProfileDto;
import com.aquasuite.ims.event.finance.CustomerDebtAuditEvent;
import com.aquasuite.ims.exception.finance.CustomerDebtErrorCode;
import com.aquasuite.ims.exception.finance.FinancialReportErrorCode;
import com.aquasuite.ims.entity.finance.PaymentInvoiceAllocation;
import com.aquasuite.ims.entity.finance.PaymentReceiptRefundSettlement;
import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.enums.finance.PaymentAllocationStatus;
import com.aquasuite.ims.enums.finance.DebtStatus;
import com.aquasuite.ims.dto.finance.request.CreditCheckRequest;
import com.aquasuite.ims.dto.finance.request.DebtCallResultRequest;
import com.aquasuite.ims.dto.finance.request.DebtReminderRequest;
import com.aquasuite.ims.dto.finance.request.ReasonRequest;
import com.aquasuite.ims.dto.finance.response.*;
import com.aquasuite.ims.integration.finance.DebtEmailNotificationPort;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.service.finance.StatementPdfService;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import com.aquasuite.ims.repository.finance.FinanceLockRepository;
import com.aquasuite.ims.repository.finance.PaymentInvoiceAllocationRepository;
import com.aquasuite.ims.repository.finance.PaymentReceiptRefundSettlementRepository;
import com.aquasuite.ims.dto.crm.response.CustomerSummaryDto;
import com.aquasuite.ims.service.finance.CustomerDebtService;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceDebtDto;
import com.aquasuite.ims.dto.sales.response.SalesOrderDebtDto;
import com.aquasuite.ims.exception.AppException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CustomerDebtServiceImpl implements CustomerDebtService {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final String VERIFIED = "VERIFIED";
    private static final String RECEIPT = "RECEIPT";

    private final CustomerService crmApi;
    private final SalesQueryService salesReceivableApi;
    private final TransactionRepository transactionRepository;
    private final PaymentInvoiceAllocationRepository paymentInvoiceAllocationRepository;
    private final PaymentReceiptRefundSettlementRepository paymentReceiptRefundSettlementRepository;
    private final AuditLogService auditQueryApi;
    private final ApplicationEventPublisher eventPublisher;
    private final DebtEmailNotificationPort emailNotificationPort;
    private final StatementPdfService statementPdfService;
    private final FinanceLockRepository financeLocks;

    /** Kiểm tra khách bị khóa trước mọi đơn mới, kể cả đơn thanh toán ngay. */
    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void requireCustomerOrderAllowed(UUID customerId) {
        lock("customer-credit:" + customerId);
        if ("BLOCKED".equalsIgnoreCase(getCustomer(customerId).status())) {
            throw new AppException(CustomerDebtErrorCode.CUSTOMER_BLOCKED);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerDebtPageResponse list(String keyword, String customerType, String debtStatus,
                                         String sortBy, String direction, int page, int size) {
        List<CustomerDebtSummaryResponse> summaries = calculateAll().stream()
                .filter(summary -> matches(summary, keyword, customerType, debtStatus))
                .sorted(debtSummaryComparator(sortBy, direction))
                .toList();
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int from = Math.min(safePage * safeSize, summaries.size());
        int to = Math.min(from + safeSize, summaries.size());
        return new CustomerDebtPageResponse(summaries.subList(from, to), safePage, safeSize,
                summaries.size(), (int) Math.ceil((double) summaries.size() / safeSize));
    }

    @Override
    @Transactional(readOnly = true)
    public DebtDashboardStatsResponse stats() {
        return statsOf(calculateAll());
    }

    @Override
    @Transactional(readOnly = true)
    public DebtOverviewResponse overview(int topOverdueLimit) {
        List<CustomerDebtSummaryResponse> summaries = calculateAll();
        List<CustomerDebtSummaryResponse> topOverdue = summaries.stream()
                .filter(value -> value.overdueBalance().compareTo(ZERO) > 0)
                .sorted(Comparator.comparing(CustomerDebtSummaryResponse::overdueBalance).reversed())
                .limit(Math.max(topOverdueLimit, 0))
                .toList();
        return new DebtOverviewResponse(statsOf(summaries), topOverdue);
    }

    private DebtDashboardStatsResponse statsOf(List<CustomerDebtSummaryResponse> summaries) {
        return DebtDashboardStatsResponse.builder()
                .totalOutstanding(summaries.stream().map(CustomerDebtSummaryResponse::outstandingBalance).reduce(ZERO, BigDecimal::add))
                .overdueCustomerCount(summaries.stream().filter(value -> value.overdueBalance().compareTo(ZERO) > 0).count())
                .creditBlockedCustomerCount(summaries.stream().filter(value -> value.debtStatus() == DebtStatus.CREDIT_BLOCKED
                        || value.debtStatus() == DebtStatus.BLACKLISTED || value.debtStatus() == DebtStatus.BLOCKED).count())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerDebtDetailResponse detail(UUID customerId) {
        CustomerDebtProfileDto customer = getCustomer(customerId);
        DebtCalculation calculation = calculate(customer, documentsFor(Set.of(customerId)));
        List<AuditLogResponse> history = auditQueryApi.findByEntity("CUSTOMER", customerId).stream()
                .filter(entry -> entry.getAction().startsWith("DEBT_") || entry.getAction().startsWith("CREDIT_")
                        || entry.getAction().startsWith("PAYMENT_ALLOCATION_")
                        || entry.getAction().startsWith("STATEMENT_") || entry.getAction().startsWith("CUSTOMER_"))
                .toList();
        return new CustomerDebtDetailResponse(customer, calculation.summary(), calculation.invoices(),
                calculation.orders(), calculation.receipts(), calculation.unallocatedReceipts(),
                calculation.unallocatedReceiptAmount(), history);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerCreditSummaryResponse creditSummary(UUID customerId) {
        CustomerDebtProfileDto customer = getCustomer(customerId);
        CustomerDebtSummaryResponse summary = calculate(customer, documentsFor(Set.of(customerId))).summary();
        return CustomerCreditSummaryResponse.builder()
                .customerId(customer.customerId())
                .customerCode(customer.customerCode())
                .customerName(customer.customerName())
                .customerStatus(customer.status())
                .creditTermDays(customer.creditTermDays())
                .creditLimit(summary.creditLimit())
                .outstandingBalance(summary.outstandingBalance())
                .overdueBalance(summary.overdueBalance())
                .availableCredit(summary.availableCredit())
                .debtStatus(summary.debtStatus())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerDebtSelfServiceResponse myDebtDetail(UUID userId) {
        if (userId == null) {
            throw new AppException(CustomerDebtErrorCode.CUSTOMER_NOT_FOUND);
        }
        CustomerSummaryDto customer = crmApi.getCustomerByUserId(userId)
                .orElseThrow(() -> new AppException(CustomerDebtErrorCode.CUSTOMER_NOT_FOUND));
        CustomerDebtProfileDto debtProfile = getCustomer(customer.customerId());
        DebtCalculation calculation = calculate(debtProfile, documentsFor(Set.of(customer.customerId())));
        Map<UUID, String> orderCodes = calculation.orders().stream()
                .collect(Collectors.toMap(OrderDebtResponse::orderId, OrderDebtResponse::orderCode));
        CustomerDebtSummaryResponse summary = calculation.summary();
        return new CustomerDebtSelfServiceResponse(
                summary.outstandingBalance(),
                summary.overdueBalance(),
                summary.issuedInvoiceReceivable(),
                summary.unallocatedAdvanceAmount(),
                summary.nearestDueDate(),
                calculation.invoices().stream()
                        .map(invoice -> new CustomerDebtSelfServiceResponse.Invoice(
                                invoice.invoiceId(),
                                invoice.invoiceCode(),
                                invoice.orderId(),
                                orderCodes.get(invoice.orderId()),
                                invoice.issueDate(),
                                invoice.dueDate(),
                                invoice.status(),
                                invoice.totalAmount(),
                                invoice.verifiedPaidAmount(),
                                invoice.outstandingAmount()))
                        .toList(),
                calculation.orders().stream()
                        .map(order -> new CustomerDebtSelfServiceResponse.Order(
                                order.orderId(),
                                order.orderCode(),
                                order.orderStatus(),
                                order.totalAmount(),
                                order.verifiedPaidAmount(),
                                order.outstandingAmount()))
                        .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public BlacklistStatusResponse blacklistStatus(UUID customerId) {
        CustomerDebtDetailResponse detail = detail(customerId);
        CustomerDebtSummaryResponse summary = detail.summary();
        boolean blacklisted = summary.debtStatus() == DebtStatus.BLACKLISTED;
        String reason = summary.debtStatus() == DebtStatus.BLOCKED
                ? "CUSTOMER_STATUS_BLOCKED"
                : blacklisted ? "OUTSTANDING_ISSUED_INVOICE_OVER_60_DAYS" : "NOT_BLACKLISTED";
        return new BlacklistStatusResponse(customerId, detail.customer().status(),
                summary.debtStatus(), blacklisted, summary.overdueBalance(), reason);
    }

    /** Kiểm tra công nợ, kỳ hạn 1–30 ngày và hạn mức đối với giá trị đơn dự kiến. */
    @Override
    @Transactional(readOnly = true)
    public CreditCheckResponse checkCredit(UUID customerId, CreditCheckRequest request) {
        lock("customer-credit:" + customerId);
        CustomerDebtProfileDto customer = getCustomer(customerId);
        DebtCalculation calculation = calculate(customer, documentsFor(Set.of(customerId)));
        boolean counter = "COUNTER".equalsIgnoreCase(request.orderChannel())
                || "POS".equalsIgnoreCase(request.orderChannel())
                || "PROJECT".equalsIgnoreCase(request.orderChannel())
                || "DIRECT_SALES".equalsIgnoreCase(request.orderChannel());
        // Retail customers may receive a one-time Shop Owner approved credit profile at the POS.
        boolean eligibleType = customer.customerType() != null;
        boolean validCreditTerm = customer.creditTermDays() != null
                && customer.creditTermDays() >= 1 && customer.creditTermDays() <= 30;
        boolean approved = counter && eligibleType && validCreditTerm && calculation.summary().debtStatus() == DebtStatus.WITHIN_TERM
                && calculation.summary().availableCredit().compareTo(request.newOrderAmount()) >= 0;
        String reason = approved ? "APPROVED"
                : calculation.summary().debtStatus() == DebtStatus.BLOCKED ? "CUSTOMER_BLOCKED"
                : calculation.summary().debtStatus() == DebtStatus.BLACKLISTED ? "BLACKLISTED"
                : !validCreditTerm ? "INVALID_CREDIT_TERM"
                : reasonFor(customer, calculation, counter, eligibleType, request.newOrderAmount());
        return CreditCheckResponse.builder().customerId(customerId).approved(approved)
                .overrideAllowed(!approved && validCreditTerm && calculation.summary().debtStatus() != DebtStatus.BLACKLISTED
                        && calculation.summary().debtStatus() != DebtStatus.BLOCKED)
                .debtStatus(calculation.summary().debtStatus()).reasonCode(reason)
                .creditLimit(calculation.summary().creditLimit()).outstandingBalance(calculation.summary().outstandingBalance())
                .overdueBalance(calculation.summary().overdueBalance()).availableCredit(calculation.summary().availableCredit()).build();
    }

    @Override
    @Transactional
    public void approveOverride(UUID orderId, ReasonRequest request, UUID actorId) {
        lock("order-credit-override:" + orderId);
        SalesOrderDebtDto order = salesReceivableApi.findOrderById(orderId)
                .orElseThrow(() -> new AppException(CustomerDebtErrorCode.INVALID_CREDIT_REQUEST));
        CustomerDebtProfileDto customer = getCustomer(order.customerId());
        DebtStatus status = calculate(customer, documentsFor(Set.of(customer.customerId()))).summary().debtStatus();
        if (status == DebtStatus.BLACKLISTED || status == DebtStatus.BLOCKED
                || customer.creditTermDays() == null || customer.creditTermDays() < 1 || customer.creditTermDays() > 30) {
            throw new AppException(CustomerDebtErrorCode.OVERRIDE_NOT_ALLOWED);
        }
        boolean alreadyOverridden = auditQueryApi.findByEntity("ORDER", orderId).stream()
                .anyMatch(entry -> "CREDIT_OVERRIDE_APPROVED".equals(entry.getAction()));
        if (alreadyOverridden) {
            throw new AppException(CustomerDebtErrorCode.OVERRIDE_NOT_ALLOWED);
        }
        publish(actorId, orderId, "ORDER", "CREDIT_OVERRIDE_APPROVED", Map.of(),
                Map.of("customerId", customer.customerId(), "orderCode", order.orderCode(), "orderAmount", order.totalAmount()), request.reason());
    }

    @Override
    @Transactional
    public DebtReminderResponse sendReminder(UUID customerId, DebtReminderRequest request, UUID actorId) {
        CustomerDebtDetailResponse detail = detail(customerId);
        if (detail.summary().outstandingBalance().compareTo(ZERO) == 0) {
            return new DebtReminderResponse(ZERO, "SKIPPED", "NOT_CONFIGURED", "Customer has paid in full.");
        }
        String emailResult = "SKIPPED";
        if (detail.customer().email() != null && !detail.customer().email().isBlank()) {
            try {
                emailNotificationPort.send(detail.customer().email(), "[AquaSuite] Debt reminder",
                        reminderBody(detail, request.reminderType()), null, null);
                emailResult = "SENT";
            } catch (RuntimeException exception) {
                emailResult = "FAILED";
            }
        }
        Map<String, Object> data = new HashMap<>();
        data.put("reminderType", request.reminderType().name());
        data.put("outstandingBalance", detail.summary().outstandingBalance());
        data.put("emailResult", emailResult);
        data.put("smsResult", "NOT_CONFIGURED");
        publish(actorId, customerId, "SENT".equals(emailResult) ? "DEBT_REMINDER_SENT" : "DEBT_REMINDER_FAILED", Map.of(), data, null);
        return new DebtReminderResponse(detail.summary().outstandingBalance(), emailResult, "NOT_CONFIGURED",
                "SENT".equals(emailResult) ? "Debt reminder dispatched successfully." : "Email reminder was not dispatched.");
    }

    @Override
    @Transactional
    public void saveCallResult(UUID customerId, DebtCallResultRequest request, UUID actorId) {
        getCustomer(customerId);
        Map<String, Object> data = new HashMap<>();
        data.put("channel", "PHONE_CALL");
        data.put("callResult", request.callResult().name());
        if (request.promisedPaymentDate() != null) data.put("promisedPaymentDate", request.promisedPaymentDate().toString());
        if (request.note() != null) data.put("note", request.note());
        publish(actorId, customerId, "DEBT_CALL_RECORDED", Map.of(), data, request.note());
    }

    @Override
    @Transactional(readOnly = true)
    public StatementDocument exportStatement(UUID customerId, UUID actorId) {
        StatementDocument document = statementPdfService.generate(detail(customerId));
        publish(actorId, customerId, "STATEMENT_EXPORTED", Map.of(), Map.of("fileName", document.fileName()), null);
        return document;
    }

    @Override
    @Transactional(readOnly = true)
    public StatementDocument exportReconciliationMinutes(UUID customerId, LocalDate from, LocalDate to, UUID actorId) {
        LocalDate effectiveTo = to != null ? to : LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        LocalDate effectiveFrom = from != null ? from : effectiveTo.withDayOfMonth(1);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new AppException(FinancialReportErrorCode.INVALID_DATE_RANGE);
        }
        StatementDocument document = statementPdfService.generateReconciliationMinutes(
                detail(customerId), effectiveFrom, effectiveTo);
        publish(actorId, customerId, "RECONCILIATION_MINUTES_EXPORTED", Map.of(),
                Map.of("fileName", document.fileName(), "from", effectiveFrom.toString(), "to", effectiveTo.toString()),
                null);
        return document;
    }

    @Override
    @Transactional
    public StatementEmailResponse emailStatement(UUID customerId, UUID actorId) {
        CustomerDebtDetailResponse detail = detail(customerId);
        if (detail.customer().email() == null || detail.customer().email().isBlank()) {
            throw new AppException(CustomerDebtErrorCode.INVALID_CREDIT_REQUEST, "Customer email is required to send a statement.");
        }
        StatementDocument document = statementPdfService.generate(detail);
        try {
            emailNotificationPort.send(detail.customer().email(), "[AquaSuite] Statement of account",
                    "Attached is your internal AquaSuite statement of account.", document.bytes(), document.fileName());
            publish(actorId, customerId, "STATEMENT_EMAILED", Map.of(), Map.of("fileName", document.fileName()), null);
            return new StatementEmailResponse("SENT", "Statement emailed successfully.");
        } catch (RuntimeException exception) {
            publish(actorId, customerId, "STATEMENT_EMAIL_FAILED", Map.of(),
                    Map.of("fileName", document.fileName(), "failureType", exception.getClass().getSimpleName()), null);
            return new StatementEmailResponse("FAILED", "Statement email was not dispatched; retry manually after correcting email configuration.");
        }
    }

    @Override
    @Transactional
    public void block(UUID customerId, ReasonRequest request, UUID actorId) {
        lock("customer-credit:" + customerId);
        CustomerDebtProfileDto customer = getCustomer(customerId);
        crmApi.updateCustomerStatus(customerId, "BLOCKED");
        publish(actorId, customerId, "CUSTOMER_BLOCKED", Map.of("status", customer.status()),
                Map.of("status", "BLOCKED"), request.reason());
    }

    @Override
    @Transactional
    public void restore(UUID customerId, ReasonRequest request, UUID actorId) {
        lock("customer-credit:" + customerId);
        CustomerDebtProfileDto customer = getCustomer(customerId);
        crmApi.updateCustomerStatus(customerId, "ACTIVE");
        publish(actorId, customerId, "CUSTOMER_RESTORED", Map.of("status", customer.status()),
                Map.of("status", "ACTIVE"), request.reason());
    }

    private List<CustomerDebtSummaryResponse> calculateAll() {
        List<CustomerDebtProfileDto> customers = crmApi.findAllDebtProfiles();
        Set<UUID> ids = customers.stream().map(CustomerDebtProfileDto::customerId).collect(Collectors.toSet());
        Documents documents = documentsFor(ids);
        return customers.stream().map(customer -> calculate(customer, documents).summary()).toList();
    }

    private Documents documentsFor(Set<UUID> customerIds) {
        List<SalesOrderDebtDto> orders = salesReceivableApi.findOrdersByCustomerIds(customerIds);
        List<SalesInvoiceDebtDto> invoices = salesReceivableApi.findInvoicesByCustomerIds(customerIds);
        List<Transaction> transactions = transactionRepository.findByCustomerIdInAndStatusIgnoreCase(customerIds, VERIFIED).stream()
                .filter(transaction -> RECEIPT.equalsIgnoreCase(transaction.getTransactionType()))
                .toList();
        return new Documents(orders, invoices, transactions);
    }

    /**
     * Tính dư đơn, dư hóa đơn đã tích hợp điện tử và khoản thu chưa gắn với hóa đơn tính nợ.
     * Hóa đơn STORE chỉ phát sinh công nợ khi hệ thống ngoài đã trả providerInvoiceId và signedAt.
     * @param customer hồ sơ và điều kiện tín dụng của khách
     * @param documents đơn, hóa đơn và khoản thu đã xác minh được đọc cho khách
     * @return kết quả tổng hợp công nợ và các danh sách chi tiết
     */
    private DebtCalculation calculate(CustomerDebtProfileDto customer, Documents documents) {
        List<SalesOrderDebtDto> orders = documents.orders().stream()
                .filter(order -> customer.customerId().equals(order.customerId()))
                .filter(order -> !"CANCELLED".equalsIgnoreCase(order.orderStatus())
                        && !"DRAFT".equalsIgnoreCase(order.orderStatus())).toList();
        Set<UUID> activeOrderIds = orders.stream().map(SalesOrderDebtDto::orderId).collect(Collectors.toSet());
        List<SalesInvoiceDebtDto> invoices = documents.invoices().stream()
                .filter(invoice -> customer.customerId().equals(invoice.customerId()))
                .filter(invoice -> activeOrderIds.contains(invoice.orderId()))
                .filter(this::isElectronicallyIntegratedInvoice).toList();
        Map<UUID, UUID> invoiceOrder = invoices.stream().collect(Collectors.toMap(SalesInvoiceDebtDto::invoiceId, SalesInvoiceDebtDto::orderId));
        Map<UUID, List<PaymentInvoiceAllocation>> allocationsByTransaction = documents.transactions().isEmpty()
                ? Map.of()
                : paymentInvoiceAllocationRepository.findByTransactionIdInAndAllocationStatus(
                                documents.transactions().stream().map(Transaction::getTransactionId).toList(), PaymentAllocationStatus.ACTIVE)
                        .stream().collect(Collectors.groupingBy(PaymentInvoiceAllocation::getTransactionId));
        Map<UUID, BigDecimal> refundedByTransaction = documents.transactions().isEmpty() ? Map.of()
                : paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(
                                documents.transactions().stream().map(Transaction::getTransactionId).toList()).stream()
                        .collect(Collectors.groupingBy(PaymentReceiptRefundSettlement::getReceiptTransactionId,
                                Collectors.reducing(ZERO, PaymentReceiptRefundSettlement::getSettledAmount, BigDecimal::add)));
        Map<UUID, BigDecimal> orderPaid = new HashMap<>();
        Map<UUID, BigDecimal> invoicePaid = new HashMap<>();
        BigDecimal unallocated = ZERO;
        List<UnallocatedReceiptResponse> unallocatedReceipts = new ArrayList<>();
        List<PaymentReceiptResponse> receiptResponses = new ArrayList<>();
        for (Transaction transaction : documents.transactions()) {
            if (!customer.customerId().equals(transaction.getCustomerId())) continue;
            UUID orderId = transaction.getOrderId() != null ? transaction.getOrderId() : invoiceOrder.get(transaction.getInvoiceId());
            List<PaymentInvoiceAllocation> activeAllocations = allocationsByTransaction
                    .getOrDefault(transaction.getTransactionId(), List.of());
            BigDecimal allocatedToCurrentInvoices = ZERO;
            for (PaymentInvoiceAllocation allocation : activeAllocations) {
                // A stale/replaced allocation must not silently erase debt; UC-26 will re-point it explicitly.
                if (invoiceOrder.containsKey(allocation.getInvoiceId())) {
                    BigDecimal allocatedAmount = amount(allocation.getAllocatedAmount());
                    invoicePaid.merge(allocation.getInvoiceId(), allocatedAmount, BigDecimal::add);
                    orderPaid.merge(invoiceOrder.get(allocation.getInvoiceId()), allocatedAmount, BigDecimal::add);
                    allocatedToCurrentInvoices = allocatedToCurrentInvoices.add(allocatedAmount);
                }
            }
            // A receipt linked to a Store invoice is still unallocated until UC-63 creates allocation rows.
            // This keeps an advance/receipt from being silently assigned to whichever delivery invoice happens to exist.
            if (transaction.getOrderId() != null) {
                BigDecimal refundedAmount = refundedByTransaction.getOrDefault(transaction.getTransactionId(), ZERO);
                BigDecimal receiptAmount = positive(amount(transaction.getAmount())
                        .subtract(allocatedToCurrentInvoices).subtract(refundedAmount));
                if (receiptAmount.compareTo(ZERO) > 0) {
                    orderPaid.merge(transaction.getOrderId(), receiptAmount, BigDecimal::add);
                    unallocated = unallocated.add(receiptAmount);
                    unallocatedReceipts.add(new UnallocatedReceiptResponse(transaction.getTransactionId(),
                            transaction.getTransactionCode(), transaction.getOrderId(), receiptAmount, transaction.getTransactionDate()));
                }
            }
            receiptResponses.add(PaymentReceiptResponse.builder()
                    .transactionId(transaction.getTransactionId()).transactionCode(transaction.getTransactionCode())
                    .orderId(transaction.getOrderId()).invoiceId(transaction.getInvoiceId()).amount(amount(transaction.getAmount()))
                    .paymentMethod(transaction.getPaymentMethod()).transactionDate(transaction.getTransactionDate())
                    .status(transaction.getStatus()).build());
        }
        List<OrderDebtResponse> orderResponses = orders.stream().map(order -> OrderDebtResponse.builder()
                .orderId(order.orderId()).orderCode(order.orderCode()).orderChannel(order.orderChannel())
                .orderStatus(order.orderStatus()).paymentStatus(order.paymentStatus()).dueDate(order.dueDate())
                .totalAmount(amount(order.totalAmount())).verifiedPaidAmount(orderPaid.getOrDefault(order.orderId(), ZERO))
                .outstandingAmount(positive(amount(order.totalAmount()).subtract(orderPaid.getOrDefault(order.orderId(), ZERO))))
                .build()).toList();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        BigDecimal overdue = ZERO;
        boolean blacklisted = false;
        List<InvoiceDebtResponse> invoiceResponses = new ArrayList<>();
        LocalDate nearestDue = null;
        for (SalesInvoiceDebtDto invoice : invoices) {
            BigDecimal paid = invoicePaid.getOrDefault(invoice.invoiceId(), ZERO);
            BigDecimal invoiceOutstanding = positive(amount(invoice.totalAmount()).subtract(paid));
            // signedAt is the legal/electronic issuance moment. issueDate is only the internal Store-invoice creation time.
            LocalDate electronicIssueDate = invoice.signedAt() != null
                    ? invoice.signedAt().toLocalDate() : invoice.issueDate().toLocalDate();
            LocalDate due = invoice.dueDate() != null ? invoice.dueDate()
                    : electronicIssueDate.plusDays(customer.creditTermDays() == null ? 0 : customer.creditTermDays());
            if (invoiceOutstanding.compareTo(ZERO) > 0) {
                if (nearestDue == null || due.isBefore(nearestDue)) nearestDue = due;
                if (due.isBefore(today)) overdue = overdue.add(invoiceOutstanding);
                if (electronicIssueDate.plusDays(60).isBefore(today)) blacklisted = true;
            }
            invoiceResponses.add(InvoiceDebtResponse.builder().invoiceId(invoice.invoiceId()).invoiceCode(invoice.invoiceCode())
                    .invoiceSymbol(invoice.invoiceSymbol()).orderId(invoice.orderId())
                    .issueDate(invoice.signedAt() != null ? invoice.signedAt() : invoice.issueDate())
                    .signedAt(invoice.signedAt()).dueDate(due).status(invoice.status()).totalAmount(amount(invoice.totalAmount()))
                    .verifiedPaidAmount(paid).outstandingAmount(invoiceOutstanding).build());
        }
        Map<UUID, BigDecimal> invoicedAmountByOrder = invoices.stream().collect(Collectors.groupingBy(
                SalesInvoiceDebtDto::orderId,
                Collectors.reducing(ZERO, invoice -> amount(invoice.totalAmount()), BigDecimal::add)));
        BigDecimal unbilledCommitment = orders.stream().map(order -> positive(amount(order.totalAmount())
                        .subtract(invoicedAmountByOrder.getOrDefault(order.orderId(), ZERO))))
                .reduce(ZERO, BigDecimal::add);
        BigDecimal issuedInvoiceReceivable = invoiceResponses.stream().map(InvoiceDebtResponse::outstandingAmount)
                .reduce(ZERO, BigDecimal::add);
        // A verified order-only receipt offsets total exposure once, until UC-63 allocates it to a specific invoice.
        BigDecimal outstanding = positive(unbilledCommitment.add(issuedInvoiceReceivable).subtract(unallocated));
        BigDecimal limit = amount(customer.creditLimit());
        // "Available credit" is capacity to place a new credit order, never an amount owed.
        // Exposure above the limit is represented by CREDIT_BLOCKED; exposing it as a negative
        // available amount is misleading, especially for customers that have never had credit.
        BigDecimal available = positive(limit.subtract(outstanding));
        DebtStatus status = resolveStatus(customer, limit, outstanding, overdue, blacklisted);
        CustomerDebtSummaryResponse summary = CustomerDebtSummaryResponse.builder().customerId(customer.customerId())
                .customerCode(customer.customerCode()).customerName(customer.customerName()).phone(customer.phone())
                .companyName(customer.companyName()).customerType(customer.customerType()).creditLimit(limit)
                .unbilledCommitment(unbilledCommitment).issuedInvoiceReceivable(issuedInvoiceReceivable)
                .unallocatedAdvanceAmount(unallocated)
                .outstandingBalance(outstanding).overdueBalance(overdue).availableCredit(available)
                .nearestDueDate(nearestDue).debtStatus(status).build();
        return new DebtCalculation(summary, invoiceResponses, orderResponses, receiptResponses, unallocated, unallocatedReceipts);
    }

    private DebtStatus resolveStatus(CustomerDebtProfileDto customer, BigDecimal limit, BigDecimal outstanding,
                                     BigDecimal overdue, boolean blacklisted) {
        if ("BLOCKED".equalsIgnoreCase(customer.status())) return DebtStatus.BLOCKED;
        if (blacklisted) return DebtStatus.BLACKLISTED;
        if (overdue.compareTo(ZERO) > 0) return DebtStatus.OVERDUE;
        if (limit.compareTo(ZERO) <= 0) return DebtStatus.NO_CREDIT;
        if (outstanding.compareTo(limit) > 0) return DebtStatus.CREDIT_BLOCKED;
        return DebtStatus.WITHIN_TERM;
    }

    private boolean isElectronicallyIntegratedInvoice(SalesInvoiceDebtDto invoice) {
        boolean operationallyLocked = "ISSUED".equalsIgnoreCase(invoice.status())
                || "DISPATCHED".equalsIgnoreCase(invoice.status());
        return operationallyLocked
                && invoice.providerInvoiceId() != null
                && !invoice.providerInvoiceId().isBlank()
                && invoice.signedAt() != null;
    }

    private boolean matches(CustomerDebtSummaryResponse value, String keyword, String customerType, String debtStatus) {
        boolean keywordMatches = keyword == null || keyword.isBlank() || contains(value.customerCode(), keyword)
                || contains(value.customerName(), keyword) || contains(value.companyName(), keyword) || contains(value.phone(), keyword);
        return keywordMatches && (customerType == null || customerType.isBlank() || customerType.equalsIgnoreCase(value.customerType()))
                && (debtStatus == null || debtStatus.isBlank() || debtStatus.equalsIgnoreCase(value.debtStatus().name()));
    }

    private Comparator<CustomerDebtSummaryResponse> debtSummaryComparator(String sortBy, String direction) {
        String normalized = sortBy == null ? "customerCode" : sortBy.trim();
        Comparator<CustomerDebtSummaryResponse> comparator = switch (normalized) {
            case "customerName" -> Comparator.comparing(CustomerDebtSummaryResponse::customerName,
                    Comparator.nullsLast(String::compareToIgnoreCase));
            case "outstandingBalance" -> Comparator.comparing(CustomerDebtSummaryResponse::outstandingBalance,
                    Comparator.nullsLast(BigDecimal::compareTo));
            case "availableCredit" -> Comparator.comparing(CustomerDebtSummaryResponse::availableCredit,
                    Comparator.nullsLast(BigDecimal::compareTo));
            case "nearestDueDate" -> Comparator.comparing(CustomerDebtSummaryResponse::nearestDueDate,
                    Comparator.nullsLast(LocalDate::compareTo));
            case "debtStatus" -> Comparator.comparing(value -> value.debtStatus().name());
            default -> Comparator.comparing(CustomerDebtSummaryResponse::customerCode,
                    Comparator.nullsLast(String::compareToIgnoreCase));
        };
        return "desc".equalsIgnoreCase(direction) ? comparator.reversed() : comparator;
    }

    private String reasonFor(CustomerDebtProfileDto customer, DebtCalculation calculation, boolean counter, boolean eligibleType, BigDecimal proposed) {
        if ("BLOCKED".equalsIgnoreCase(customer.status())) return "CUSTOMER_BLOCKED";
        if (calculation.summary().debtStatus() == DebtStatus.BLACKLISTED) return "BLACKLISTED";
        if (!counter || !eligibleType || calculation.summary().creditLimit().compareTo(ZERO) <= 0) return "CREDIT_NOT_AVAILABLE";
        if (calculation.summary().overdueBalance().compareTo(ZERO) > 0) return "OVERDUE";
        if (calculation.summary().availableCredit().compareTo(proposed) < 0) return "LIMIT_EXCEEDED";
        return "CREDIT_NOT_AVAILABLE";
    }

    private CustomerDebtProfileDto getCustomer(UUID customerId) {
        return crmApi.getDebtProfile(customerId).orElseThrow(() -> new AppException(CustomerDebtErrorCode.CUSTOMER_NOT_FOUND));
    }

    private void publish(UUID actorId, UUID customerId, String action, Map<String, Object> oldData, Map<String, Object> newData, String reason) {
        publish(actorId, customerId, "CUSTOMER", action, oldData, newData, reason);
    }

    private void publish(UUID actorId, UUID entityId, String entityType, String action, Map<String, Object> oldData, Map<String, Object> newData, String reason) {
        eventPublisher.publishEvent(new CustomerDebtAuditEvent(UUID.randomUUID(), actorId, entityId, entityType, action,
                oldData, newData, reason, Instant.now()));
    }

    private String reminderBody(CustomerDebtDetailResponse detail, DebtReminderRequest.ReminderType type) {
        return "Dear " + detail.customer().customerName() + ",\n"
                + (type == DebtReminderRequest.ReminderType.UPCOMING ? "This is a friendly upcoming payment reminder. " : "Your payment is overdue. ")
                + "Outstanding amount: " + detail.summary().outstandingBalance() + ".";
    }

    /** Transaction-scoped lock serializes finance actions for one business aggregate. */
    private void lock(String key) {
        financeLocks.lockCreditKey(key);
    }

    private static BigDecimal amount(BigDecimal value) { return value == null ? ZERO : value; }
    private static BigDecimal positive(BigDecimal value) { return value.max(ZERO); }
    private static boolean contains(String value, String keyword) { return value != null && value.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT)); }

    private record Documents(List<SalesOrderDebtDto> orders, List<SalesInvoiceDebtDto> invoices, List<Transaction> transactions) {}
    private record DebtCalculation(CustomerDebtSummaryResponse summary, List<InvoiceDebtResponse> invoices,
                                   List<OrderDebtResponse> orders, List<PaymentReceiptResponse> receipts,
                                   BigDecimal unallocatedReceiptAmount,
                                   List<UnallocatedReceiptResponse> unallocatedReceipts) {}
}
