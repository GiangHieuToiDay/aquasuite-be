package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.dto.finance.command.PendingCustomerRefundCommand;
import com.aquasuite.ims.dto.finance.response.VerifiedPaymentSummary;
import com.aquasuite.ims.dto.finance.response.RefundSettlementView;
import com.aquasuite.ims.entity.finance.PaymentReceiptRefundSettlement;
import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.finance.PaymentVoucherErrorCode;
import com.aquasuite.ims.repository.finance.PaymentReceiptRefundSettlementRepository;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PaymentSettlementServiceImpl {
    private final TransactionRepository transactionRepository;
    private final PaymentReceiptRefundSettlementRepository paymentReceiptRefundSettlementRepository;
    @Transactional(readOnly = true)
    public VerifiedPaymentSummary getVerifiedPaymentSummary(UUID orderId) {
        BigDecimal amount = transactionRepository.sumVerifiedAmountByOrderId(orderId);
        BigDecimal netVerified = amount == null ? BigDecimal.ZERO : amount.max(BigDecimal.ZERO);
        return new VerifiedPaymentSummary(orderId, netVerified);
    }
    @Transactional
    public UUID createPendingCustomerRefund(PendingCustomerRefundCommand command) {
        Transaction refund = Transaction.builder()
                .transactionCode("REFUND-" + UUID.randomUUID())
                .transactionType("EXPENSE")
                .paymentType("REFUND")
                .category("CUSTOMER_REFUND")
                .customerId(command.customerId())
                .orderId(command.orderId())
                .invoiceId(command.invoiceId())
                .amount(command.amount())
                .paymentMethod("ORIGINAL_PAYMENT")
                .status("PENDING")
                .description(command.reason())
                .createdBy(command.requestedBy())
                .build();
        return transactionRepository.save(refund).getTransactionId();
    }
    @Transactional(readOnly = true)
    public Optional<RefundSettlementView> findCustomerRefund(UUID transactionId) {
        return transactionRepository.findById(transactionId)
                .filter(transaction -> "EXPENSE".equalsIgnoreCase(transaction.getTransactionType())
                        && "CUSTOMER_REFUND".equalsIgnoreCase(transaction.getCategory()))
                .map(transaction -> new RefundSettlementView(transaction.getTransactionId(), transaction.getOrderId(),
                        transaction.getAmount(), transaction.getStatus()));
    }

    /**
     * Xác nhận đã thực chi hoàn tiền cho khách hàng (UC-26):
     * chuyển bút toán EXPENSE/CUSTOMER_REFUND sang VERIFIED và phân bổ FIFO vào các phiếu thu gốc
     * bằng PaymentReceiptRefundSettlement để tránh phần tiền đã hoàn quay lại hàng đợi UC-25.1.
     */
    @Transactional
    public void confirmCustomerRefundPaid(UUID refundTransactionId, UUID actorId, String voucherCode) {
        if (refundTransactionId == null) {
            throw new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE);
        }
        Transaction refund = transactionRepository.findByIdForUpdate(refundTransactionId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE));

        if (!"EXPENSE".equalsIgnoreCase(refund.getTransactionType())
                || !"CUSTOMER_REFUND".equalsIgnoreCase(refund.getCategory())
                || !"PENDING".equalsIgnoreCase(refund.getStatus())) {
            throw new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE);
        }

        UUID resolvedActor = Objects.requireNonNull(actorId, "actorId must not be null");
        OffsetDateTime now = OffsetDateTime.now();
        refund.setStatus("VERIFIED");
        refund.setApprovedBy(resolvedActor);
        refund.setApprovedAt(now);
        if (voucherCode != null && !voucherCode.isBlank()) {
            String refTag = "[Phiếu chi: " + voucherCode.trim() + "]";
            String currentDesc = refund.getDescription();
            if (currentDesc == null || currentDesc.isBlank()) {
                refund.setDescription("Chi hoàn tiền khách hàng " + refTag);
            } else if (!currentDesc.contains(voucherCode.trim())) {
                refund.setDescription(currentDesc + " " + refTag);
            }
        }
        transactionRepository.saveAndFlush(refund);

        if (refund.getOrderId() == null || refund.getAmount() == null || refund.getAmount().signum() <= 0) {
            return;
        }

        BigDecimal alreadySettledForRefund = nonNullZero(
                paymentReceiptRefundSettlementRepository.sumByRefundTransactionId(refundTransactionId));
        BigDecimal remainingToSettle = refund.getAmount().subtract(alreadySettledForRefund).max(BigDecimal.ZERO);
        if (remainingToSettle.signum() <= 0) {
            return;
        }

        List<Transaction> verifiedReceipts = transactionRepository
                .findByOrderIdAndTransactionTypeIgnoreCase(refund.getOrderId(), "RECEIPT").stream()
                .filter(t -> "VERIFIED".equalsIgnoreCase(t.getStatus())
                        && t.getAmount() != null && t.getAmount().signum() > 0)
                .sorted(Comparator.comparing(Transaction::getTransactionDate,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Transaction::getTransactionId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (verifiedReceipts.isEmpty()) {
            return;
        }

        List<UUID> receiptIds = verifiedReceipts.stream()
                .map(Transaction::getTransactionId)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, BigDecimal> settledByReceipt = receiptIds.isEmpty()
                ? Map.of()
                : paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(receiptIds).stream()
                        .collect(Collectors.groupingBy(
                                PaymentReceiptRefundSettlement::getReceiptTransactionId,
                                Collectors.reducing(BigDecimal.ZERO,
                                        s -> nonNullZero(s.getSettledAmount()),
                                        BigDecimal::add)));

        String settlementReason = (voucherCode != null && !voucherCode.isBlank())
                ? "Chi hoàn tiền khách hàng theo phiếu chi " + voucherCode.trim()
                : "Chi hoàn tiền khách hàng";

        List<PaymentReceiptRefundSettlement> settlements = new ArrayList<>();
        for (Transaction receipt : verifiedReceipts) {
            if (remainingToSettle.signum() <= 0) {
                break;
            }
            BigDecimal receiptAmount = nonNullZero(receipt.getAmount());
            BigDecimal settledOnReceipt = settledByReceipt.getOrDefault(receipt.getTransactionId(), BigDecimal.ZERO);
            BigDecimal availableOnReceipt = receiptAmount.subtract(settledOnReceipt).max(BigDecimal.ZERO);
            if (availableOnReceipt.signum() <= 0) {
                continue;
            }
            BigDecimal settleAmount = remainingToSettle.min(availableOnReceipt);
            settlements.add(PaymentReceiptRefundSettlement.builder()
                    .settlementId(UUID.randomUUID())
                    .receiptTransactionId(receipt.getTransactionId())
                    .refundTransactionId(refund.getTransactionId())
                    .sourceOrderId(refund.getOrderId())
                    .settledAmount(settleAmount)
                    .settledBy(resolvedActor)
                    .settledAt(now)
                    .reason(settlementReason)
                    .build());
            remainingToSettle = remainingToSettle.subtract(settleAmount);
        }
        if (!settlements.isEmpty()) {
            paymentReceiptRefundSettlementRepository.saveAllAndFlush(settlements);
        }
    }

    /**
     * Đảo bút toán chi hoàn tiền khi Chủ cửa hàng hủy (VOIDED) phiếu chi hoàn tiền:
     * đưa giao dịch hoàn tiền về PENDING và xóa các bản ghi PaymentReceiptRefundSettlement đã tạo.
     */
    @Transactional
    public void reverseCustomerRefundPaid(UUID refundTransactionId, String reason) {
        if (refundTransactionId == null) {
            throw new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE);
        }
        Transaction refund = transactionRepository.findByIdForUpdate(refundTransactionId)
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE));

        if (!"EXPENSE".equalsIgnoreCase(refund.getTransactionType())
                || !"CUSTOMER_REFUND".equalsIgnoreCase(refund.getCategory())) {
            throw new AppException(PaymentVoucherErrorCode.REFUND_TRANSACTION_NOT_ELIGIBLE);
        }

        refund.setStatus("PENDING");
        refund.setApprovedBy(null);
        refund.setApprovedAt(null);
        if (reason != null && !reason.isBlank()) {
            String note = "[Đảo chi hoàn tiền: " + reason.trim() + "]";
            String currentDesc = refund.getDescription();
            refund.setDescription(currentDesc == null || currentDesc.isBlank() ? note : currentDesc + " " + note);
        }
        transactionRepository.saveAndFlush(refund);

        List<PaymentReceiptRefundSettlement> settlements = paymentReceiptRefundSettlementRepository.findAll().stream()
                .filter(s -> refundTransactionId.equals(s.getRefundTransactionId()))
                .toList();
        if (!settlements.isEmpty()) {
            paymentReceiptRefundSettlementRepository.deleteAll(settlements);
        }
    }

    private static BigDecimal nonNullZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
