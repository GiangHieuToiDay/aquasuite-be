package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.enums.finance.PaymentAllocationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.Optional;

/** Truy vấn giao dịch phục vụ theo dõi thanh toán và công nợ khách hàng. */
public interface TransactionRepository extends JpaRepository<Transaction, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<Transaction> {
    /**
     * Tìm giao dịch của các khách theo trạng thái, không phân biệt chữ hoa thường.
     * @param customerIds danh sách mã khách hàng
     * @param status trạng thái cần tìm
     * @return các giao dịch phù hợp
     */
    List<Transaction> findByCustomerIdInAndStatusIgnoreCase(Collection<UUID> customerIds, String status);
    /**
     * Lấy giao dịch theo đơn và loại thu/chi để tính lịch sử, tổng tiền thanh toán.
     * @param orderId mã đơn hàng
     * @param transactionType loại giao dịch cần tìm
     * @return các giao dịch phù hợp
     */
    List<Transaction> findByOrderIdAndTransactionTypeIgnoreCase(UUID orderId, String transactionType);
    /**
     * Tìm yêu cầu đã xử lý để tránh tạo thêm giao dịch khi client gửi lại.
     * @param idempotencyKey mã chống ghi trùng của yêu cầu
     * @return giao dịch đã ghi nếu mã tồn tại
     */
    Optional<Transaction> findByIdempotencyKey(UUID idempotencyKey);

    /**
     * Khóa bi quan (PESSIMISTIC_WRITE) một giao dịch theo mã để quyết định UC-70
     * không bị hai kế toán xử lý đồng thời.
     * @param id mã giao dịch cần khóa
     * @return giao dịch đã khóa trong transaction hiện tại
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Transaction t WHERE t.transactionId = :id")
    Optional<Transaction> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Lấy mã đơn của một giao dịch dưới dạng scalar, KHÔNG nạp entity vào persistence context.
     * Dùng trước khi khóa để lần nạp entity đầu tiên (findByIdForUpdate) đọc được trạng thái mới nhất,
     * tránh đọc trạng thái cũ bị cache.
     * @param id mã giao dịch
     * @return mã đơn nếu giao dịch tồn tại
     */
    @Query("SELECT t.orderId FROM Transaction t WHERE t.transactionId = :id")
    Optional<UUID> findOrderIdById(@Param("id") UUID id);

    /**
     * Danh sách khoản chuyển khoản đang chờ xác minh (UC-70), lọc theo loại/phương thức/trạng thái.
     * @param transactionType loại giao dịch (RECEIPT)
     * @param paymentMethod phương thức (BANK_TRANSFER)
     * @param status trạng thái (PENDING)
     * @param pageable thông tin phân trang
     * @return trang các khoản phù hợp
     */
    Page<Transaction> findByTransactionTypeIgnoreCaseAndPaymentMethodIgnoreCaseAndStatusIgnoreCase(
            String transactionType, String paymentMethod, String status, Pageable pageable);

    /**
     * Như trên nhưng giới hạn trong một đơn cụ thể.
     * @param orderId mã đơn cần lọc
     * @param transactionType loại giao dịch (RECEIPT)
     * @param paymentMethod phương thức (BANK_TRANSFER)
     * @param status trạng thái (PENDING)
     * @param pageable thông tin phân trang
     * @return trang các khoản phù hợp thuộc đơn
     */
    Page<Transaction> findByOrderIdAndTransactionTypeIgnoreCaseAndPaymentMethodIgnoreCaseAndStatusIgnoreCase(
            UUID orderId, String transactionType, String paymentMethod, String status, Pageable pageable);

    /** Verified order-level receipts on non-cancelled orders with money still available for UC-63 allocation. */
    @Query(value = """
            select t from Transaction t
            where upper(t.transactionType) = 'RECEIPT'
              and upper(t.status) = 'VERIFIED'
              and t.orderId is not null
              and t.amount > 0
              and not exists (select 1 from Order o
                              where o.orderId = t.orderId
                                and upper(o.orderStatus) = 'CANCELLED')
              and not exists (select 1 from OrderModificationRequest m
                              where m.orderId = t.orderId
                                and m.requestStatus = com.aquasuite.ims.enums.sales.OrderModificationRequestStatus.PENDING_CANCEL)
              and t.amount > coalesce((select sum(a.allocatedAmount) from PaymentInvoiceAllocation a
                                       where a.transactionId = t.transactionId
                                         and a.allocationStatus = :activeStatus), 0)
                              + coalesce((select sum(s.settledAmount) from PaymentReceiptRefundSettlement s
                                          where s.receiptTransactionId = t.transactionId), 0)
            order by t.transactionDate desc, t.transactionId desc
            """,
            countQuery = """
            select count(t) from Transaction t
            where upper(t.transactionType) = 'RECEIPT'
              and upper(t.status) = 'VERIFIED'
              and t.orderId is not null
              and t.amount > 0
              and not exists (select 1 from Order o
                              where o.orderId = t.orderId
                                and upper(o.orderStatus) = 'CANCELLED')
              and not exists (select 1 from OrderModificationRequest m
                              where m.orderId = t.orderId
                                and m.requestStatus = com.aquasuite.ims.enums.sales.OrderModificationRequestStatus.PENDING_CANCEL)
              and t.amount > coalesce((select sum(a.allocatedAmount) from PaymentInvoiceAllocation a
                                       where a.transactionId = t.transactionId
                                         and a.allocationStatus = :activeStatus), 0)
                              + coalesce((select sum(s.settledAmount) from PaymentReceiptRefundSettlement s
                                          where s.receiptTransactionId = t.transactionId), 0)
            """)
    Page<Transaction> findVerifiedReceiptsWithRemainingAllocation(
            @Param("activeStatus") PaymentAllocationStatus activeStatus,
            Pageable pageable);

    /** Fully allocated/refunded verified receipts remain available as an Accountant audit ledger. */
    @Query(value = """
            select t from Transaction t
            where upper(t.transactionType) = 'RECEIPT'
              and upper(t.status) = 'VERIFIED'
              and t.orderId is not null
              and t.amount > 0
              and t.amount <= coalesce((select sum(a.allocatedAmount) from PaymentInvoiceAllocation a
                                        where a.transactionId = t.transactionId
                                          and a.allocationStatus = :activeStatus), 0)
                               + coalesce((select sum(s.settledAmount) from PaymentReceiptRefundSettlement s
                                           where s.receiptTransactionId = t.transactionId), 0)
            order by t.transactionDate desc, t.transactionId desc
            """,
            countQuery = """
            select count(t) from Transaction t
            where upper(t.transactionType) = 'RECEIPT'
              and upper(t.status) = 'VERIFIED'
              and t.orderId is not null
              and t.amount > 0
              and t.amount <= coalesce((select sum(a.allocatedAmount) from PaymentInvoiceAllocation a
                                        where a.transactionId = t.transactionId
                                          and a.allocationStatus = :activeStatus), 0)
                               + coalesce((select sum(s.settledAmount) from PaymentReceiptRefundSettlement s
                                           where s.receiptTransactionId = t.transactionId), 0)
            """)
    Page<Transaction> findFullyAllocatedVerifiedReceipts(
            @Param("activeStatus") PaymentAllocationStatus activeStatus,
            Pageable pageable);

    @Query(value = """
            select t from Transaction t
            where upper(t.transactionType) = 'RECEIPT'
              and upper(t.status) = 'VERIFIED'
              and t.orderId is not null
              and t.amount > 0
            order by t.transactionDate desc, t.transactionId desc
            """,
            countQuery = """
            select count(t) from Transaction t
            where upper(t.transactionType) = 'RECEIPT'
              and upper(t.status) = 'VERIFIED'
              and t.orderId is not null
              and t.amount > 0
            """)
    Page<Transaction> findAllVerifiedOrderReceipts(Pageable pageable);



    @Query("""
            select coalesce(sum(
                case
                    when upper(transaction.transactionType) = 'RECEIPT' then transaction.amount
                    when upper(transaction.transactionType) = 'EXPENSE'
                         and upper(coalesce(transaction.category, '')) = 'CUSTOMER_REFUND'
                         then -transaction.amount
                    else 0
                end
            ), 0)
            from Transaction transaction
            where transaction.orderId = :orderId
              and upper(transaction.status) = 'VERIFIED'
            """)
    BigDecimal sumVerifiedAmountByOrderId(@Param("orderId") UUID orderId);
}


