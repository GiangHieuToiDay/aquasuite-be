package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.request.ConfirmVoucherPaidRequest;
import com.aquasuite.ims.dto.finance.request.CreatePaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.VoucherActionReasonRequest;
import com.aquasuite.ims.dto.finance.request.VoucherSupplierAllocationItemRequest;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherDetailResponse;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.entity.finance.PaymentReceiptRefundSettlement;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.entity.finance.Transaction;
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
import com.aquasuite.ims.repository.finance.PaymentReceiptRefundSettlementRepository;
import com.aquasuite.ims.repository.finance.PaymentVoucherRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceRepository;
import com.aquasuite.ims.repository.finance.SupplierPaymentAllocationRepository;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.service.finance.impl.PaymentSettlementServiceImpl;
import com.aquasuite.ims.service.finance.impl.PaymentVoucherServiceImpl;
import com.aquasuite.ims.service.iam.IamQueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentVoucherServiceImplTest {

    @Mock private CashAccountRepository cashAccountRepository;
    @Mock private PaymentVoucherRepository paymentVoucherRepository;
    @Mock private SupplierInvoiceRepository supplierInvoiceRepository;
    @Mock private SupplierPaymentAllocationRepository supplierPaymentAllocationRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private PaymentSettlementServiceImpl paymentSettlementService;
    @Mock private IamQueryService iamQueryService;
    @Mock private SupplierRepository supplierRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private OrderRepository orderRepository;

    @InjectMocks
    private PaymentVoucherServiceImpl service;

    private UUID accountantId;
    private UUID otherAccountantId;
    private UUID ownerId;
    private UUID cashAccountId;
    private UUID bankAccountId;
    private UUID supplierId;
    private UUID customerId;
    private UUID orderId;
    private CashAccount mainCash;
    private CashAccount mainBank;

    @BeforeEach
    void setUp() {
        accountantId = UUID.randomUUID();
        otherAccountantId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        cashAccountId = UUID.randomUUID();
        bankAccountId = UUID.randomUUID();
        supplierId = UUID.randomUUID();
        customerId = UUID.randomUUID();
        orderId = UUID.randomUUID();

        mainCash = CashAccount.builder()
                .cashAccountId(cashAccountId)
                .accountCode("CASH_MAIN")
                .accountName("Quỹ tiền mặt chính")
                .accountType(CashAccountType.CASH)
                .openingBalance(new BigDecimal("50000000.00"))
                .currentBalance(new BigDecimal("50000000.00"))
                .minAlertBalance(new BigDecimal("10000000.00"))
                .isDefault(true)
                .status(CashAccountStatus.ACTIVE)
                .build();

        mainBank = CashAccount.builder()
                .cashAccountId(bankAccountId)
                .accountCode("BANK_MAIN")
                .accountName("Vietcombank")
                .accountType(CashAccountType.BANK)
                .bankName("Vietcombank")
                .bankAccountNo("0011009998888")
                .accountHolder("CONG TY TNHH AQUASUITE VIET NAM")
                .openingBalance(new BigDecimal("200000000.00"))
                .currentBalance(new BigDecimal("200000000.00"))
                .minAlertBalance(new BigDecimal("20000000.00"))
                .isDefault(true)
                .status(CashAccountStatus.ACTIVE)
                .build();

        lenient().when(paymentVoucherRepository.saveAndFlush(any(PaymentVoucher.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(cashAccountRepository.save(any(CashAccount.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(supplierInvoiceRepository.save(any(SupplierInvoice.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(supplierPaymentAllocationRepository.saveAllAndFlush(anyCollection()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(iamQueryService.getUserById(accountantId)).thenReturn(
                UserSummaryDto.builder().id(accountantId).username("ketoan1").fullName("Nguyễn Thị Kế Toán").build());
        lenient().when(iamQueryService.getUserById(otherAccountantId)).thenReturn(
                UserSummaryDto.builder().id(otherAccountantId).username("ketoan2").fullName("Trần Kế Toán Trưởng").build());
        lenient().when(iamQueryService.getUserById(ownerId)).thenReturn(
                UserSummaryDto.builder().id(ownerId).username("owner").fullName("Chủ Cửa Hàng").build());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void setCallerRole(String role) {
        var auth = new UsernamePasswordAuthenticationToken(
                "user",
                "token",
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    // ── 1. Auto isPnlCounted & Accounting Mapping ──────────────────────────────

    @Test
    void createVoucherForcesPnlFalseForSupplierPaymentEvenIfRequestedTrue() {
        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        when(paymentVoucherRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(cashAccountRepository.findById(bankAccountId)).thenReturn(Optional.of(mainBank));
        when(supplierRepository.existsById(supplierId)).thenReturn(true);
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainBank));

        CreatePaymentVoucherRequest request = CreatePaymentVoucherRequest.builder()
                .idempotencyKey(UUID.randomUUID())
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER)
                .supplierId(supplierId)
                .cashAccountId(bankAccountId)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .isPnlCounted(true) // must be forced false
                .amount(new BigDecimal("12000000.00"))
                .recipientName("NCC Bơm Nước ABC")
                .reason("Thanh toán công nợ nhập hàng")
                .submitImmediately(true)
                .build();

        PaymentVoucherDetailResponse result = service.createVoucher(request);

        assertThat(result.getIsPnlCounted()).isFalse();
        assertThat(result.getDebitAccount()).isEqualTo("331");
        assertThat(result.getCreditAccount()).isEqualTo("112");
        assertThat(result.getStatus()).isEqualTo(PaymentVoucherStatus.PENDING_APPROVAL);
        assertThat(result.getAmountInWords()).isEqualTo("Mười hai triệu đồng chẵn");
        assertThat(result.getOfficialForm().getPrimaryFormCode()).isEqualTo("05-TT");
    }

    @Test
    void createVoucherForcesPnlFalseForCustomerRefundEvenIfRequestedTrue() {
        UUID refundTxId = UUID.randomUUID();
        Transaction refundTx = Transaction.builder()
                .transactionId(refundTxId)
                .transactionCode("REFUND-001")
                .transactionType("EXPENSE")
                .category("CUSTOMER_REFUND")
                .status("PENDING")
                .customerId(customerId)
                .orderId(orderId)
                .amount(new BigDecimal("2500000.00"))
                .build();

        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        when(paymentVoucherRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(cashAccountRepository.findById(cashAccountId)).thenReturn(Optional.of(mainCash));
        when(transactionRepository.findById(refundTxId)).thenReturn(Optional.of(refundTx));
        when(paymentVoucherRepository.findFirstByLinkedRefundTransactionIdAndStatusNotIn(eq(refundTxId), anyCollection()))
                .thenReturn(Optional.empty());
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainCash));

        CreatePaymentVoucherRequest request = CreatePaymentVoucherRequest.builder()
                .idempotencyKey(UUID.randomUUID())
                .voucherCategory(PaymentVoucherCategory.CUSTOMER_REFUND)
                .payeeType(PayeeType.CUSTOMER)
                .linkedRefundTransactionId(refundTxId)
                .cashAccountId(cashAccountId)
                .paymentMethod(VoucherPaymentMethod.CASH)
                .isPnlCounted(true) // must be forced false
                .amount(new BigDecimal("2500000.00"))
                .recipientName("Anh Minh Khách Hàng")
                .reason("Hoàn tiền hủy đơn")
                .build();

        PaymentVoucherDetailResponse result = service.createVoucher(request);

        assertThat(result.getIsPnlCounted()).isFalse();
        assertThat(result.getDebitAccount()).isEqualTo("131");
        assertThat(result.getCreditAccount()).isEqualTo("111");
        assertThat(result.getCustomerId()).isEqualTo(customerId);
        assertThat(result.getOrderId()).isEqualTo(orderId);
    }

    @Test
    void createVoucherDefaultsPnlTrueForOperatingExpense() {
        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        when(paymentVoucherRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(cashAccountRepository.findById(cashAccountId)).thenReturn(Optional.of(mainCash));
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainCash));

        CreatePaymentVoucherRequest request = CreatePaymentVoucherRequest.builder()
                .idempotencyKey(UUID.randomUUID())
                .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                .payeeType(PayeeType.OTHER)
                .cashAccountId(cashAccountId)
                .paymentMethod(VoucherPaymentMethod.CASH)
                .isPnlCounted(null) // defaults to true
                .amount(new BigDecimal("3500000.00"))
                .recipientName("Điện lực TP.HCM")
                .reason("Tiền điện cửa hàng tháng 12")
                .build();

        PaymentVoucherDetailResponse result = service.createVoucher(request);

        assertThat(result.getIsPnlCounted()).isTrue();
        assertThat(result.getDebitAccount()).isEqualTo("642");
        assertThat(result.getCreditAccount()).isEqualTo("111");
        assertThat(result.getStatus()).isEqualTo(PaymentVoucherStatus.DRAFT);
    }

    // ── 2. Approval Threshold > 20,000,000 VND ─────────────────────────────────

    @Test
    void approveVoucherOver20MillionBlockedForAccountantAndAllowedForShopOwner() {
        UUID voucherId = UUID.randomUUID();
        PaymentVoucher bigVoucher = PaymentVoucher.builder()
                .voucherId(voucherId)
                .voucherCode("DNTT-202612-0001")
                .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                .payeeType(PayeeType.OTHER)
                .cashAccountId(bankAccountId)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .debitAccount("642")
                .creditAccount("112")
                .isPnlCounted(true)
                .voucherDate(LocalDate.now())
                .amount(new BigDecimal("25000000.00"))
                .recipientName("Chủ mặt bằng")
                .reason("Thuê mặt bằng quý")
                .status(PaymentVoucherStatus.PENDING_APPROVAL)
                .requiresOwnerApproval(true)
                .createdBy(accountantId)
                .build();

        when(paymentVoucherRepository.findByIdForUpdate(voucherId)).thenReturn(Optional.of(bigVoucher));
        when(iamQueryService.getCurrentUserId()).thenReturn(otherAccountantId);
        setCallerRole("ACCOUNTANT");

        assertThatThrownBy(() -> service.approveVoucher(voucherId))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(PaymentVoucherErrorCode.OWNER_APPROVAL_REQUIRED);
        verify(paymentVoucherRepository, never()).saveAndFlush(any());

        // Now Shop Owner approves successfully
        when(iamQueryService.getCurrentUserId()).thenReturn(ownerId);
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainBank));
        setCallerRole("SHOP_OWNER");

        PaymentVoucherDetailResponse approved = service.approveVoucher(voucherId);
        assertThat(approved.getStatus()).isEqualTo(PaymentVoucherStatus.APPROVED);
        assertThat(approved.getApprovedBy()).isEqualTo(ownerId);
        assertThat(approved.getOfficialForm().getPrimaryFormCode()).isEqualTo("UNC");
    }

    // ── 3. Self-Approval Blocked for Accountant, Allowed for Shop Owner ────────

    @Test
    void approveVoucherBlocksSelfApprovalForAccountantButAllowsForShopOwner() {
        UUID voucherId = UUID.randomUUID();
        PaymentVoucher smallVoucher = PaymentVoucher.builder()
                .voucherId(voucherId)
                .voucherCode("DNTT-202612-0002")
                .voucherCategory(PaymentVoucherCategory.PETTY_CASH)
                .payeeType(PayeeType.STAFF)
                .cashAccountId(cashAccountId)
                .paymentMethod(VoucherPaymentMethod.CASH)
                .debitAccount("642")
                .creditAccount("111")
                .isPnlCounted(true)
                .voucherDate(LocalDate.now())
                .amount(new BigDecimal("2000000.00"))
                .recipientName("Nhân viên giao nhận")
                .reason("Tạm ứng xăng xe")
                .status(PaymentVoucherStatus.PENDING_APPROVAL)
                .requiresOwnerApproval(false)
                .createdBy(accountantId)
                .build();

        when(paymentVoucherRepository.findByIdForUpdate(voucherId)).thenReturn(Optional.of(smallVoucher));
        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        setCallerRole("ACCOUNTANT");

        assertThatThrownBy(() -> service.approveVoucher(voucherId))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(PaymentVoucherErrorCode.SELF_APPROVAL_FORBIDDEN);

        // Shop Owner creating & approving their own voucher is permitted
        smallVoucher.setCreatedBy(ownerId);
        when(iamQueryService.getCurrentUserId()).thenReturn(ownerId);
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainCash));
        setCallerRole("SHOP_OWNER");

        PaymentVoucherDetailResponse approved = service.approveVoucher(voucherId);
        assertThat(approved.getStatus()).isEqualTo(PaymentVoucherStatus.APPROVED);
        assertThat(approved.getApprovedBy()).isEqualTo(ownerId);
        assertThat(approved.getOfficialForm().getPrimaryFormCode()).isEqualTo("02-TT");
    }

    // ── 4. confirmPaid Balance Deduction, AP Invoice Update & Guardrails ───────

    @Test
    void confirmPaidDeductsCashBalanceAndMarksSupplierInvoicePaid() {
        UUID voucherId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();

        PaymentVoucher approvedVoucher = PaymentVoucher.builder()
                .voucherId(voucherId)
                .voucherCode("DNTT-202612-0003")
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER)
                .supplierId(supplierId)
                .cashAccountId(bankAccountId)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .debitAccount("331")
                .creditAccount("112")
                .isPnlCounted(false)
                .voucherDate(LocalDate.of(2026, 12, 5))
                .amount(new BigDecimal("19500000.00"))
                .paymentDiscountAmount(new BigDecimal("500000.00"))
                .recipientName("NCC Thiết bị Bể Bơi")
                .reason("Thanh toán hóa đơn INV-01")
                .status(PaymentVoucherStatus.APPROVED)
                .createdBy(accountantId)
                .approvedBy(ownerId)
                .build();

        SupplierPaymentAllocation allocation = SupplierPaymentAllocation.builder()
                .allocationId(UUID.randomUUID())
                .voucherId(voucherId)
                .supplierInvoiceId(invoiceId)
                .allocatedAmount(new BigDecimal("19500000.00"))
                .discountAmount(new BigDecimal("500000.00"))
                .status(SupplierAllocationStatus.ACTIVE)
                .build();

        SupplierInvoice invoice = SupplierInvoice.builder()
                .supplierInvoiceId(invoiceId)
                .systemInvoiceCode("SINV-202612-0001")
                .supplierId(supplierId)
                .supplierInvoiceNo("000123")
                .invoiceDate(LocalDate.of(2026, 12, 1))
                .dueDate(LocalDate.of(2026, 12, 31))
                .totalAmount(new BigDecimal("20000000.00"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.MATCHED)
                .discrepancyApproved(false)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .createdBy(accountantId)
                .build();

        when(paymentVoucherRepository.findByIdForUpdate(voucherId)).thenReturn(Optional.of(approvedVoucher));
        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        when(cashAccountRepository.findByIdForUpdate(bankAccountId)).thenReturn(Optional.of(mainBank));
        when(supplierPaymentAllocationRepository.findByVoucherIdAndStatus(voucherId, SupplierAllocationStatus.ACTIVE))
                .thenReturn(List.of(allocation));
        when(supplierInvoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainBank));
        when(supplierInvoiceRepository.findAllById(any())).thenReturn(List.of(invoice));

        PaymentVoucherDetailResponse paid = service.confirmPaid(
                voucherId, ConfirmVoucherPaidRequest.builder().bankReferenceNo("FT26339001").build());

        assertThat(paid.getStatus()).isEqualTo(PaymentVoucherStatus.PAID);
        assertThat(paid.getVoucherCode()).startsWith("PC-");
        assertThat(paid.getBankReferenceNo()).isEqualTo("FT26339001");
        assertThat(mainBank.getCurrentBalance()).isEqualByComparingTo("180500000.00");
        assertThat(invoice.getPaidAmount()).isEqualByComparingTo("20000000.00");
        assertThat(invoice.getPaymentStatus()).isEqualTo(SupplierInvoicePaymentStatus.PAID);
    }

    @Test
    void confirmPaidRejectsInsufficientBalanceAndDoublePayment() {
        UUID voucherId = UUID.randomUUID();
        mainCash.setCurrentBalance(new BigDecimal("1000000.00"));

        PaymentVoucher approvedVoucher = PaymentVoucher.builder()
                .voucherId(voucherId)
                .voucherCode("DNTT-202612-0004")
                .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                .payeeType(PayeeType.OTHER)
                .cashAccountId(cashAccountId)
                .paymentMethod(VoucherPaymentMethod.CASH)
                .debitAccount("642")
                .creditAccount("111")
                .isPnlCounted(true)
                .voucherDate(LocalDate.now())
                .amount(new BigDecimal("5000000.00"))
                .recipientName("Nhà cung cấp dịch vụ")
                .reason("Chi sửa chữa")
                .status(PaymentVoucherStatus.APPROVED)
                .createdBy(accountantId)
                .build();

        when(paymentVoucherRepository.findByIdForUpdate(voucherId)).thenReturn(Optional.of(approvedVoucher));
        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        when(cashAccountRepository.findByIdForUpdate(cashAccountId)).thenReturn(Optional.of(mainCash));

        assertThatThrownBy(() -> service.confirmPaid(voucherId, null))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(PaymentVoucherErrorCode.INSUFFICIENT_CASH_BALANCE);
        assertThat(mainCash.getCurrentBalance()).isEqualByComparingTo("1000000.00");

        // Already PAID -> reject double payment
        approvedVoucher.setStatus(PaymentVoucherStatus.PAID);
        assertThatThrownBy(() -> service.confirmPaid(voucherId, null))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(PaymentVoucherErrorCode.INVALID_VOUCHER_STATUS);
    }

    // ── 5. CUSTOMER_REFUND confirmPaid invokes PaymentSettlementServiceImpl ────

    @Test
    void confirmPaidForCustomerRefundInvokesSettlementService() {
        UUID voucherId = UUID.randomUUID();
        UUID refundTxId = UUID.randomUUID();
        PaymentVoucher refundVoucher = PaymentVoucher.builder()
                .voucherId(voucherId)
                .voucherCode("DNTT-202612-0005")
                .voucherCategory(PaymentVoucherCategory.CUSTOMER_REFUND)
                .payeeType(PayeeType.CUSTOMER)
                .customerId(customerId)
                .orderId(orderId)
                .linkedRefundTransactionId(refundTxId)
                .cashAccountId(bankAccountId)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .debitAccount("131")
                .creditAccount("112")
                .isPnlCounted(false)
                .voucherDate(LocalDate.of(2026, 12, 5))
                .amount(new BigDecimal("4500000.00"))
                .recipientName("Nguyễn Văn Khách")
                .reason("Hoàn tiền đơn hủy")
                .status(PaymentVoucherStatus.APPROVED)
                .createdBy(accountantId)
                .approvedBy(otherAccountantId)
                .build();

        when(paymentVoucherRepository.findByIdForUpdate(voucherId)).thenReturn(Optional.of(refundVoucher));
        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        when(cashAccountRepository.findByIdForUpdate(bankAccountId)).thenReturn(Optional.of(mainBank));
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainBank));

        PaymentVoucherDetailResponse paid = service.confirmPaid(voucherId, null);

        assertThat(paid.getStatus()).isEqualTo(PaymentVoucherStatus.PAID);
        assertThat(mainBank.getCurrentBalance()).isEqualByComparingTo("195500000.00");
        verify(paymentSettlementService).confirmCustomerRefundPaid(
                eq(refundTxId), eq(accountantId), eq(paid.getVoucherCode()));
    }

    // ── 6. Three-Way Mismatch Blocks SUPPLIER_PAYMENT ──────────────────────────

    @Test
    void createVoucherBlocksSupplierPaymentWhenInvoiceMismatchedWithoutApproval() {
        UUID invoiceId = UUID.randomUUID();
        SupplierInvoice mismatchedInvoice = SupplierInvoice.builder()
                .supplierInvoiceId(invoiceId)
                .systemInvoiceCode("SINV-202612-0009")
                .supplierId(supplierId)
                .supplierInvoiceNo("INV-MISMATCH")
                .invoiceDate(LocalDate.now())
                .dueDate(LocalDate.now().plusDays(15))
                .totalAmount(new BigDecimal("10000000.00"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.MISMATCHED)
                .discrepancyApproved(false)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .createdBy(accountantId)
                .build();

        when(iamQueryService.getCurrentUserId()).thenReturn(accountantId);
        when(paymentVoucherRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(cashAccountRepository.findById(bankAccountId)).thenReturn(Optional.of(mainBank));
        when(supplierRepository.existsById(supplierId)).thenReturn(true);
        when(supplierInvoiceRepository.findById(invoiceId)).thenReturn(Optional.of(mismatchedInvoice));

        CreatePaymentVoucherRequest request = CreatePaymentVoucherRequest.builder()
                .idempotencyKey(UUID.randomUUID())
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER)
                .supplierId(supplierId)
                .cashAccountId(bankAccountId)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .amount(new BigDecimal("10000000.00"))
                .recipientName("NCC Lệch 3 chiều")
                .reason("Chi trả hóa đơn lệch")
                .supplierAllocations(List.of(
                        VoucherSupplierAllocationItemRequest.builder()
                                .supplierInvoiceId(invoiceId)
                                .allocatedAmount(new BigDecimal("10000000.00"))
                                .build()))
                .build();

        assertThatThrownBy(() -> service.createVoucher(request))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH);
        verify(paymentVoucherRepository, never()).saveAndFlush(any());
    }

    @Test
    void voidVoucherRestoresCashAndReversesSupplierAllocations() {
        UUID voucherId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        mainBank.setCurrentBalance(new BigDecimal("190000000.00"));

        PaymentVoucher paidVoucher = PaymentVoucher.builder()
                .voucherId(voucherId)
                .voucherCode("PC-202612-0010")
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER)
                .supplierId(supplierId)
                .cashAccountId(bankAccountId)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .debitAccount("331")
                .creditAccount("112")
                .isPnlCounted(false)
                .voucherDate(LocalDate.now())
                .amount(new BigDecimal("10000000.00"))
                .recipientName("NCC A")
                .reason("Chi sai số tài khoản")
                .status(PaymentVoucherStatus.PAID)
                .createdBy(accountantId)
                .approvedBy(ownerId)
                .paidBy(accountantId)
                .build();

        SupplierPaymentAllocation alloc = SupplierPaymentAllocation.builder()
                .allocationId(UUID.randomUUID())
                .voucherId(voucherId)
                .supplierInvoiceId(invoiceId)
                .allocatedAmount(new BigDecimal("10000000.00"))
                .discountAmount(BigDecimal.ZERO)
                .status(SupplierAllocationStatus.ACTIVE)
                .build();

        SupplierInvoice invoice = SupplierInvoice.builder()
                .supplierInvoiceId(invoiceId)
                .systemInvoiceCode("SINV-202612-0010")
                .supplierId(supplierId)
                .supplierInvoiceNo("INV-10")
                .invoiceDate(LocalDate.now())
                .dueDate(LocalDate.now().plusDays(10))
                .totalAmount(new BigDecimal("10000000.00"))
                .paidAmount(new BigDecimal("10000000.00"))
                .matchingStatus(ThreeWayMatchStatus.MATCHED)
                .paymentStatus(SupplierInvoicePaymentStatus.PAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .createdBy(accountantId)
                .build();

        when(paymentVoucherRepository.findByIdForUpdate(voucherId)).thenReturn(Optional.of(paidVoucher));
        when(iamQueryService.getCurrentUserId()).thenReturn(ownerId);
        when(cashAccountRepository.findByIdForUpdate(bankAccountId)).thenReturn(Optional.of(mainBank));
        when(supplierPaymentAllocationRepository.findByVoucherIdAndStatus(voucherId, SupplierAllocationStatus.ACTIVE))
                .thenReturn(List.of(alloc), List.of());
        when(supplierInvoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(supplierPaymentAllocationRepository.findByVoucherIdAndStatus(voucherId, SupplierAllocationStatus.REVERSED))
                .thenReturn(List.of(alloc));
        when(cashAccountRepository.findAllById(any())).thenReturn(List.of(mainBank));
        when(supplierInvoiceRepository.findAllById(any())).thenReturn(List.of(invoice));

        PaymentVoucherDetailResponse voided = service.voidVoucher(
                voucherId, VoucherActionReasonRequest.builder().reason("Chuyển nhầm TK ngân hàng").build());

        assertThat(voided.getStatus()).isEqualTo(PaymentVoucherStatus.VOIDED);
        assertThat(mainBank.getCurrentBalance()).isEqualByComparingTo("200000000.00");
        assertThat(invoice.getPaidAmount()).isEqualByComparingTo("0.00");
        assertThat(invoice.getPaymentStatus()).isEqualTo(SupplierInvoicePaymentStatus.UNPAID);
        assertThat(alloc.getStatus()).isEqualTo(SupplierAllocationStatus.REVERSED);
    }

    // ── 7. PaymentSettlementServiceImpl FIFO Refund Settlement Tests ───────────

    @Nested
    class PaymentSettlementRefundTests {

        @Mock private TransactionRepository settlementTxRepo;
        @Mock private PaymentReceiptRefundSettlementRepository settlementRepo;
        @InjectMocks private PaymentSettlementServiceImpl settlementService;

        @Test
        @SuppressWarnings("unchecked")
        void confirmCustomerRefundPaidMarksVerifiedAndSettlesReceiptsFifo() {
            UUID refundId = UUID.randomUUID();
            UUID r1Id = UUID.randomUUID();
            UUID r2Id = UUID.randomUUID();
            UUID actor = UUID.randomUUID();

            Transaction refundTx = Transaction.builder()
                    .transactionId(refundId)
                    .transactionCode("REFUND-1")
                    .transactionType("EXPENSE")
                    .category("CUSTOMER_REFUND")
                    .status("PENDING")
                    .orderId(orderId)
                    .customerId(customerId)
                    .amount(new BigDecimal("7000000.00"))
                    .description("Hoàn tiền đơn hủy")
                    .build();

            Transaction receipt1 = Transaction.builder()
                    .transactionId(r1Id)
                    .transactionCode("PAY-1")
                    .transactionType("RECEIPT")
                    .status("VERIFIED")
                    .orderId(orderId)
                    .amount(new BigDecimal("5000000.00"))
                    .transactionDate(OffsetDateTime.now().minusDays(2))
                    .build();

            Transaction receipt2 = Transaction.builder()
                    .transactionId(r2Id)
                    .transactionCode("PAY-2")
                    .transactionType("RECEIPT")
                    .status("VERIFIED")
                    .orderId(orderId)
                    .amount(new BigDecimal("6000000.00"))
                    .transactionDate(OffsetDateTime.now().minusDays(1))
                    .build();

            PaymentReceiptRefundSettlement priorR1Settlement = PaymentReceiptRefundSettlement.builder()
                    .settlementId(UUID.randomUUID())
                    .receiptTransactionId(r1Id)
                    .refundTransactionId(UUID.randomUUID())
                    .sourceOrderId(orderId)
                    .settledAmount(new BigDecimal("1000000.00"))
                    .settledBy(actor)
                    .settledAt(OffsetDateTime.now().minusDays(1))
                    .reason("Prior partial refund")
                    .build();

            when(settlementTxRepo.findByIdForUpdate(refundId)).thenReturn(Optional.of(refundTx));
            when(settlementTxRepo.saveAndFlush(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));
            when(settlementRepo.sumByRefundTransactionId(refundId)).thenReturn(BigDecimal.ZERO);
            when(settlementTxRepo.findByOrderIdAndTransactionTypeIgnoreCase(orderId, "RECEIPT"))
                    .thenReturn(List.of(receipt2, receipt1));
            when(settlementRepo.findByReceiptTransactionIdIn(anyCollection()))
                    .thenReturn(List.of(priorR1Settlement));

            settlementService.confirmCustomerRefundPaid(refundId, actor, "PC-202612-0099");

            assertThat(refundTx.getStatus()).isEqualTo("VERIFIED");
            assertThat(refundTx.getApprovedBy()).isEqualTo(actor);
            assertThat(refundTx.getDescription()).contains("PC-202612-0099");

            ArgumentCaptor<List<PaymentReceiptRefundSettlement>> captor = ArgumentCaptor.forClass(List.class);
            verify(settlementRepo).saveAllAndFlush(captor.capture());
            List<PaymentReceiptRefundSettlement> created = captor.getValue();
            assertThat(created).hasSize(2);
            // receipt1 had 5M - 1M prior = 4M available; receipt2 takes remaining 3M
            assertThat(created.get(0).getReceiptTransactionId()).isEqualTo(r1Id);
            assertThat(created.get(0).getSettledAmount()).isEqualByComparingTo("4000000.00");
            assertThat(created.get(1).getReceiptTransactionId()).isEqualTo(r2Id);
            assertThat(created.get(1).getSettledAmount()).isEqualByComparingTo("3000000.00");
        }

        @Test
        void reverseCustomerRefundPaidResetsPendingAndDeletesSettlements() {
            UUID refundId = UUID.randomUUID();
            Transaction refundTx = Transaction.builder()
                    .transactionId(refundId)
                    .transactionCode("REFUND-2")
                    .transactionType("EXPENSE")
                    .category("CUSTOMER_REFUND")
                    .status("VERIFIED")
                    .orderId(orderId)
                    .customerId(customerId)
                    .amount(new BigDecimal("3000000.00"))
                    .approvedBy(ownerId)
                    .approvedAt(OffsetDateTime.now())
                    .build();

            PaymentReceiptRefundSettlement matching = PaymentReceiptRefundSettlement.builder()
                    .settlementId(UUID.randomUUID())
                    .receiptTransactionId(UUID.randomUUID())
                    .refundTransactionId(refundId)
                    .sourceOrderId(orderId)
                    .settledAmount(new BigDecimal("3000000.00"))
                    .settledBy(ownerId)
                    .settledAt(OffsetDateTime.now())
                    .reason("Paid")
                    .build();

            PaymentReceiptRefundSettlement unrelated = PaymentReceiptRefundSettlement.builder()
                    .settlementId(UUID.randomUUID())
                    .receiptTransactionId(UUID.randomUUID())
                    .refundTransactionId(UUID.randomUUID())
                    .sourceOrderId(orderId)
                    .settledAmount(new BigDecimal("1000000.00"))
                    .settledBy(ownerId)
                    .settledAt(OffsetDateTime.now())
                    .reason("Other")
                    .build();

            when(settlementTxRepo.findByIdForUpdate(refundId)).thenReturn(Optional.of(refundTx));
            when(settlementTxRepo.saveAndFlush(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));
            when(settlementRepo.findAll()).thenReturn(List.of(matching, unrelated));

            settlementService.reverseCustomerRefundPaid(refundId, "Voided voucher");

            assertThat(refundTx.getStatus()).isEqualTo("PENDING");
            assertThat(refundTx.getApprovedBy()).isNull();
            assertThat(refundTx.getApprovedAt()).isNull();
            verify(settlementRepo).deleteAll(List.of(matching));
        }
    }
}
