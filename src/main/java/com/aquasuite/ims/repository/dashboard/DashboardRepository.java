package com.aquasuite.ims.repository.dashboard;

import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.repository.dashboard.projection.CountAmountProjection;
import com.aquasuite.ims.repository.dashboard.projection.DailyOrderProjection;
import com.aquasuite.ims.repository.dashboard.projection.DailyReceiptProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryAlertCountsProjection;
import com.aquasuite.ims.repository.dashboard.projection.LowStockItemProjection;
import com.aquasuite.ims.repository.dashboard.projection.PendingWorkProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository chỉ đọc cho dashboard tổng quan.
 * Mọi khoảng thời gian là nửa mở [from, to) trên cột TIMESTAMPTZ;
 * chuỗi theo ngày được quy đổi theo múi giờ Việt Nam (Asia/Ho_Chi_Minh).
 */
@org.springframework.stereotype.Repository
public interface DashboardRepository extends Repository<Order, UUID> {

    /** Số đơn và tổng giá trị đơn (không tính CANCELLED) có order_date trong khoảng. */
    @Query(value = """
            SELECT COUNT(*) AS count, COALESCE(SUM(total_amount), 0) AS amount
            FROM public.orders
            WHERE order_date >= :from
              AND order_date < :to
              AND UPPER(order_status) <> 'CANCELLED'
            """, nativeQuery = true)
    CountAmountProjection getOrderTotals(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** Tổng phiếu thu (RECEIPT) đã xác minh có transaction_date trong khoảng. */
    @Query(value = """
            SELECT COALESCE(SUM(amount), 0)
            FROM public.transactions
            WHERE UPPER(transaction_type) = 'RECEIPT'
              AND UPPER(status) = 'VERIFIED'
              AND transaction_date >= :from
              AND transaction_date < :to
            """, nativeQuery = true)
    BigDecimal getVerifiedReceipts(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** Tổng tiền hoàn cho khách (EXPENSE / CUSTOMER_REFUND) đã xác minh trong khoảng. */
    @Query(value = """
            SELECT COALESCE(SUM(amount), 0)
            FROM public.transactions
            WHERE UPPER(transaction_type) = 'EXPENSE'
              AND UPPER(category) = 'CUSTOMER_REFUND'
              AND UPPER(status) = 'VERIFIED'
              AND transaction_date >= :from
              AND transaction_date < :to
            """, nativeQuery = true)
    BigDecimal getVerifiedCustomerRefunds(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** Tổng giá trị hóa đơn bán ở trạng thái ISSUED, theo thời điểm phát hành. */
    @Query(value = """
            SELECT COALESCE(SUM(total_amount), 0)
            FROM public.sales_invoices
            WHERE UPPER(status) = 'ISSUED'
              AND COALESCE(issued_at, issue_date) >= :from
              AND COALESCE(issued_at, issue_date) < :to
            """, nativeQuery = true)
    BigDecimal getIssuedInvoiceTotal(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** Số đơn và tổng giá trị đơn (không tính CANCELLED) theo từng ngày giờ Việt Nam. */
    @Query(value = """
            SELECT CAST(order_date AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date) AS date,
                   COUNT(*) AS orderCount,
                   COALESCE(SUM(total_amount), 0) AS orderValue
            FROM public.orders
            WHERE order_date >= :from
              AND order_date < :to
              AND UPPER(order_status) <> 'CANCELLED'
            GROUP BY CAST(order_date AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date)
            """, nativeQuery = true)
    List<DailyOrderProjection> getDailyOrders(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** Tổng tiền thu (RECEIPT VERIFIED) theo từng ngày giờ Việt Nam. */
    @Query(value = """
            SELECT CAST(transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date) AS date,
                   COALESCE(SUM(amount), 0) AS collected
            FROM public.transactions
            WHERE UPPER(transaction_type) = 'RECEIPT'
              AND UPPER(status) = 'VERIFIED'
              AND transaction_date >= :from
              AND transaction_date < :to
            GROUP BY CAST(transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date)
            """, nativeQuery = true)
    List<DailyReceiptProjection> getDailyReceipts(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** Số SKU tồn thấp và hết hàng theo cùng quy tắc tồn khả dụng của tra cứu tồn kho (UC-31). */
    @Query(value = """
            SELECT
              COUNT(*) FILTER (WHERE minimum_qty > 0
                                 AND (on_hand_qty - reserved_qty) > 0
                                 AND (on_hand_qty - reserved_qty) <= minimum_qty) AS lowStockCount,
              COUNT(*) FILTER (WHERE (on_hand_qty - reserved_qty) <= 0) AS outOfStockCount
            FROM public.inventories
            """, nativeQuery = true)
    InventoryAlertCountsProjection getStockAlertCounts();

    /** Các SKU hết hàng hoặc tồn thấp, ưu tiên hết hàng rồi đến tỷ lệ khả dụng/ngưỡng thấp nhất. */
    @Query(value = """
            SELECT i.variant_id AS variantId,
                   v.sku AS sku,
                   p.product_name AS productName,
                   v.variant_name AS variantName,
                   i.warehouse_code AS warehouseCode,
                   (i.on_hand_qty - i.reserved_qty) AS availableQty,
                   i.minimum_qty AS minimumQty
            FROM public.inventories i
            JOIN public.product_variants v ON v.variant_id = i.variant_id
            JOIN public.products p ON p.product_id = v.product_id
            WHERE (i.on_hand_qty - i.reserved_qty) <= 0
               OR (i.minimum_qty > 0 AND (i.on_hand_qty - i.reserved_qty) <= i.minimum_qty)
            ORDER BY CASE WHEN (i.on_hand_qty - i.reserved_qty) <= 0 THEN 0 ELSE 1 END,
                     (i.on_hand_qty - i.reserved_qty) / NULLIF(i.minimum_qty, 0) NULLS FIRST,
                     v.sku
            LIMIT :limit
            """, nativeQuery = true)
    List<LowStockItemProjection> getLowStockItems(@Param("limit") int limit);

    /** Đếm các việc đang chờ xử lý trên toàn cửa hàng. */
    @Query(value = """
            SELECT
              (SELECT COUNT(*) FROM public.orders WHERE UPPER(order_status) = 'PENDING_CONFIRMATION')
                  AS ordersPendingConfirmation,
              (SELECT COUNT(*) FROM public.transactions
                  WHERE UPPER(transaction_type) = 'RECEIPT'
                    AND UPPER(payment_method) = 'BANK_TRANSFER'
                    AND UPPER(status) = 'PENDING')
                  AS paymentsPendingVerification,
              (SELECT COUNT(*) FROM public.quotations WHERE status = 'PENDING_APPROVAL')
                  AS quotationsPendingApproval,
              (SELECT COUNT(*) FROM public.order_modification_requests
                  WHERE request_status IN ('PENDING_REVIEW', 'PENDING_CANCEL'))
                  AS orderModificationRequestsPending,
              (SELECT COUNT(*) FROM public.customer_credit_profile_requests WHERE status = 'PENDING')
                  AS creditProfileRequestsPending,
              (SELECT COUNT(*) FROM public.warranty_tickets WHERE status IN ('NEW', 'IN_PROGRESS'))
                  AS warrantyTicketsOpen,
              (SELECT COUNT(*) FROM public.deliveries WHERE UPPER(delivery_status) IN ('FAILED', 'RESCHEDULED'))
                  AS deliveriesWithIssues,
              (SELECT COUNT(*) FROM public.purchase_orders WHERE status IN ('CONFIRMED', 'PARTIALLY_RECEIVED'))
                  AS purchaseOrdersAwaitingReceipt,
              (SELECT COUNT(*) FROM public.transactions t
                  WHERE UPPER(t.transaction_type) = 'RECEIPT'
                    AND UPPER(t.status) = 'VERIFIED'
                    AND t.order_id IS NOT NULL
                    AND t.amount > 0
                    AND t.amount > COALESCE((SELECT SUM(a.allocated_amount)
                                             FROM public.payment_invoice_allocations a
                                             WHERE a.transaction_id = t.transaction_id
                                               AND a.allocation_status = 'ACTIVE'), 0)
                                 + COALESCE((SELECT SUM(s.settled_amount)
                                             FROM public.payment_receipt_refund_settlements s
                                             WHERE s.receipt_transaction_id = t.transaction_id), 0))
                  AS receiptsUnallocated
            """, nativeQuery = true)
    PendingWorkProjection getPendingWork();
}
