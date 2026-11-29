package com.aquasuite.ims.repository.dashboard.store;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.DailyPoint;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.InventoryKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.LowStockItem;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.PendingWork;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Truy vấn tổng hợp chỉ đọc cho dashboard. Mọi khoảng thời gian là nửa mở [from, to)
 * và cột thời gian đều là TIMESTAMPTZ; ngày trong chuỗi theo ngày được quy đổi theo giờ Việt Nam.
 */
@Repository
@RequiredArgsConstructor
public class DashboardStatsStore {
    private static final String ZONE = "Asia/Ho_Chi_Minh";

    private final JdbcTemplate jdbc;

    /** Số đơn và tổng giá trị đơn (không tính CANCELLED) có order_date trong khoảng. */
    public CountAmount orderTotals(OffsetDateTime from, OffsetDateTime to) {
        return jdbc.queryForObject("""
                select count(*), coalesce(sum(total_amount), 0) from public.orders
                where order_date >= ? and order_date < ? and upper(order_status) <> 'CANCELLED'
                """, (rs, n) -> new CountAmount(rs.getLong(1), rs.getBigDecimal(2)), from, to);
    }

    /** Tổng phiếu thu (RECEIPT) đã xác minh có transaction_date trong khoảng. */
    public BigDecimal verifiedReceipts(OffsetDateTime from, OffsetDateTime to) {
        return jdbc.queryForObject("""
                select coalesce(sum(amount), 0) from public.transactions
                where upper(transaction_type) = 'RECEIPT' and upper(status) = 'VERIFIED'
                  and transaction_date >= ? and transaction_date < ?
                """, BigDecimal.class, from, to);
    }

    /** Tổng tiền hoàn cho khách (EXPENSE / CUSTOMER_REFUND) đã xác minh trong khoảng. */
    public BigDecimal verifiedCustomerRefunds(OffsetDateTime from, OffsetDateTime to) {
        return jdbc.queryForObject("""
                select coalesce(sum(amount), 0) from public.transactions
                where upper(transaction_type) = 'EXPENSE' and upper(category) = 'CUSTOMER_REFUND'
                  and upper(status) = 'VERIFIED'
                  and transaction_date >= ? and transaction_date < ?
                """, BigDecimal.class, from, to);
    }

    /** Tổng giá trị hóa đơn bán ở trạng thái ISSUED, theo thời điểm phát hành. */
    public BigDecimal issuedInvoiceTotal(OffsetDateTime from, OffsetDateTime to) {
        return jdbc.queryForObject("""
                select coalesce(sum(total_amount), 0) from public.sales_invoices
                where upper(status) = 'ISSUED'
                  and coalesce(issued_at, issue_date) >= ? and coalesce(issued_at, issue_date) < ?
                """, BigDecimal.class, from, to);
    }

    /** Số đơn, giá trị đơn và tiền thu theo từng ngày; ngày không có dữ liệu vẫn có mặt với giá trị 0. */
    public List<DailyPoint> dailyTrend(LocalDate fromDate, LocalDate toDate, OffsetDateTime from, OffsetDateTime to) {
        Map<LocalDate, CountAmount> orders = new HashMap<>();
        jdbc.query("""
                select (order_date at time zone '%s')::date d, count(*), coalesce(sum(total_amount), 0)
                from public.orders
                where order_date >= ? and order_date < ? and upper(order_status) <> 'CANCELLED'
                group by d
                """.formatted(ZONE),
                rs -> { orders.put(rs.getObject(1, LocalDate.class), new CountAmount(rs.getLong(2), rs.getBigDecimal(3))); },
                from, to);
        Map<LocalDate, BigDecimal> receipts = new HashMap<>();
        jdbc.query("""
                select (transaction_date at time zone '%s')::date d, coalesce(sum(amount), 0)
                from public.transactions
                where upper(transaction_type) = 'RECEIPT' and upper(status) = 'VERIFIED'
                  and transaction_date >= ? and transaction_date < ?
                group by d
                """.formatted(ZONE),
                rs -> { receipts.put(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2)); },
                from, to);
        return fromDate.datesUntil(toDate.plusDays(1)).map(date -> {
            CountAmount order = orders.getOrDefault(date, CountAmount.EMPTY);
            return new DailyPoint(date, order.count(), order.amount(), receipts.getOrDefault(date, BigDecimal.ZERO));
        }).toList();
    }

    /** Số SKU tồn thấp và hết hàng theo cùng quy tắc tồn khả dụng của tra cứu tồn kho (UC-31). */
    public InventoryKpi stockAlertCounts() {
        return jdbc.queryForObject("""
                select
                  count(*) filter (where minimum_qty > 0 and (on_hand_qty - reserved_qty) > 0
                                   and (on_hand_qty - reserved_qty) <= minimum_qty),
                  count(*) filter (where (on_hand_qty - reserved_qty) <= 0)
                from public.inventories
                """, (rs, n) -> new InventoryKpi(rs.getLong(1), rs.getLong(2)));
    }

    /** Các SKU hết hàng hoặc tồn thấp, ưu tiên hết hàng rồi đến tỷ lệ khả dụng/ngưỡng thấp nhất. */
    public List<LowStockItem> lowStockItems(int limit) {
        return jdbc.query("""
                select i.variant_id, v.sku, p.product_name, v.variant_name, i.warehouse_code,
                       (i.on_hand_qty - i.reserved_qty) available_qty, i.minimum_qty
                from public.inventories i
                join public.product_variants v on v.variant_id = i.variant_id
                join public.products p on p.product_id = v.product_id
                where (i.on_hand_qty - i.reserved_qty) <= 0
                   or (i.minimum_qty > 0 and (i.on_hand_qty - i.reserved_qty) <= i.minimum_qty)
                order by case when (i.on_hand_qty - i.reserved_qty) <= 0 then 0 else 1 end,
                         (i.on_hand_qty - i.reserved_qty) / nullif(i.minimum_qty, 0) nulls first,
                         v.sku
                limit ?
                """, (rs, n) -> {
                    BigDecimal available = rs.getBigDecimal("available_qty");
                    return new LowStockItem(rs.getObject("variant_id", UUID.class), rs.getString("sku"),
                            rs.getString("product_name"), rs.getString("variant_name"), rs.getString("warehouse_code"),
                            available, rs.getBigDecimal("minimum_qty"),
                            available.signum() <= 0 ? "OUT_OF_STOCK" : "LOW_STOCK");
                }, limit);
    }

    /** Đếm các việc đang chờ xử lý trên toàn cửa hàng. */
    public PendingWork pendingWork() {
        return jdbc.queryForObject("""
                select
                  (select count(*) from public.orders where upper(order_status) = 'PENDING_CONFIRMATION'),
                  (select count(*) from public.transactions where upper(transaction_type) = 'RECEIPT'
                      and upper(payment_method) = 'BANK_TRANSFER' and upper(status) = 'PENDING'),
                  (select count(*) from public.quotations where status = 'PENDING_APPROVAL'),
                  (select count(*) from public.order_modification_requests
                      where request_status in ('PENDING_REVIEW', 'PENDING_CANCEL')),
                  (select count(*) from public.customer_credit_profile_requests where status = 'PENDING'),
                  (select count(*) from public.warranty_tickets where status in ('NEW', 'IN_PROGRESS')),
                  (select count(*) from public.deliveries where upper(delivery_status) in ('FAILED', 'RESCHEDULED')),
                  (select count(*) from public.purchase_orders where status in ('CONFIRMED', 'PARTIALLY_RECEIVED')),
                  (select count(*) from public.transactions t
                      where upper(t.transaction_type) = 'RECEIPT' and upper(t.status) = 'VERIFIED'
                        and t.order_id is not null and t.amount > 0
                        and t.amount > coalesce((select sum(a.allocated_amount) from public.payment_invoice_allocations a
                                                 where a.transaction_id = t.transaction_id
                                                   and a.allocation_status = 'ACTIVE'), 0)
                                     + coalesce((select sum(s.settled_amount) from public.payment_receipt_refund_settlements s
                                                 where s.receipt_transaction_id = t.transaction_id), 0))
                """, (rs, n) -> new PendingWork(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getLong(9)));
    }

    /** Cặp số lượng và tổng tiền. */
    public record CountAmount(long count, BigDecimal amount) {
        static final CountAmount EMPTY = new CountAmount(0, BigDecimal.ZERO);
    }
}
