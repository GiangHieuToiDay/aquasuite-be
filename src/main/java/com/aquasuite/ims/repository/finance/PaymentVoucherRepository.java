package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentVoucherRepository
        extends JpaRepository<PaymentVoucher, UUID>, JpaSpecificationExecutor<PaymentVoucher> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM PaymentVoucher v WHERE v.voucherId = :id")
    Optional<PaymentVoucher> findByIdForUpdate(@Param("id") UUID id);

    Optional<PaymentVoucher> findByIdempotencyKey(UUID idempotencyKey);

    boolean existsByVoucherCode(String voucherCode);

    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(CAST(:receiptId AS text), 0))) locked", nativeQuery = true)
    int lockGoodsReceipt(@Param("receiptId") UUID receiptId);

    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(concat('voucher-request:', CAST(:requestId AS text)), 0))) locked", nativeQuery = true)
    int lockPaymentRequest(@Param("requestId") UUID requestId);

    Optional<PaymentVoucher> findFirstBySourceGoodsReceiptIdAndStatusNotIn(UUID receiptId, Collection<PaymentVoucherStatus> statuses);

    @Query(value = """
        SELECT v.* FROM payment_vouchers v JOIN goods_receipts g ON g.goods_receipt_id = :receiptId
        WHERE v.status NOT IN ('REJECTED','CANCELLED','VOIDED') AND v.voucher_category = 'SUPPLIER_PAYMENT'
          AND (v.source_goods_receipt_id = :receiptId OR (v.source_goods_receipt_id IS NULL AND
            (v.reason = concat('Thanh toán tiền nhập hàng theo phiếu nhập kho ', g.receipt_code)
             OR v.reason LIKE concat('Thanh toán tiền nhập hàng theo phiếu nhập kho ', g.receipt_code, ' (%'))))
        ORDER BY v.created_at DESC LIMIT 1
        """, nativeQuery = true)
    Optional<PaymentVoucher> findActiveByGoodsReceiptIncludingLegacy(@Param("receiptId") UUID receiptId);



    Optional<PaymentVoucher> findFirstByLinkedRefundTransactionIdAndStatusNotIn(
            UUID linkedRefundTransactionId, Collection<PaymentVoucherStatus> excludedStatuses);

    List<PaymentVoucher> findByLinkedRefundTransactionIdIn(Collection<UUID> refundTransactionIds);

    List<PaymentVoucher> findBySupplierIdAndStatusOrderByVoucherDateAscCreatedAtAsc(
            UUID supplierId, PaymentVoucherStatus status);

    List<PaymentVoucher> findByCashAccountIdAndStatusAndVoucherDateBetweenOrderByVoucherDateAscPaidAtAsc(
            UUID cashAccountId, PaymentVoucherStatus status, LocalDate from, LocalDate to);

    List<PaymentVoucher> findByTargetCashAccountIdAndStatusAndVoucherDateBetweenOrderByVoucherDateAscPaidAtAsc(
            UUID targetCashAccountId, PaymentVoucherStatus status, LocalDate from, LocalDate to);

    List<PaymentVoucher> findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
            PaymentVoucherStatus status, LocalDate from, LocalDate to);

    List<PaymentVoucher> findByStatusAndIsPnlCountedTrueAndVoucherDateBetweenOrderByVoucherDateDesc(
            PaymentVoucherStatus status, LocalDate from, LocalDate to);

    long countByStatus(PaymentVoucherStatus status);

    List<PaymentVoucher> findTop20ByStatusInOrderByCreatedAtAsc(Collection<PaymentVoucherStatus> statuses);

    @Query("""
            SELECT COALESCE(SUM(v.amount), 0) FROM PaymentVoucher v
            WHERE v.status = com.aquasuite.ims.enums.finance.PaymentVoucherStatus.PAID
              AND v.voucherDate BETWEEN :from AND :to
              AND v.voucherCategory <> com.aquasuite.ims.enums.finance.PaymentVoucherCategory.INTERNAL_TRANSFER
            """)
    BigDecimal sumExternalDisbursements(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("""
            SELECT COALESCE(SUM(v.amount), 0) FROM PaymentVoucher v
            WHERE v.status = com.aquasuite.ims.enums.finance.PaymentVoucherStatus.PAID
              AND v.isPnlCounted = true
              AND v.voucherDate BETWEEN :from AND :to
            """)
    BigDecimal sumPaidPnlExpenses(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
