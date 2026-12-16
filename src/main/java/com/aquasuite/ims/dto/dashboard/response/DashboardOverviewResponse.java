package com.aquasuite.ims.dto.dashboard.response;

import com.aquasuite.ims.dto.finance.response.CustomerDebtSummaryResponse;
import com.aquasuite.ims.dto.finance.response.DebtDashboardStatsResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Dữ liệu dashboard tổng quan của Shop Owner cho một khoảng ngày (tính theo giờ Việt Nam).
 *
 * @param period            khoảng ngày đang xem và kỳ liền trước cùng độ dài để so sánh
 * @param orders            số đơn và giá trị đơn (không tính đơn đã hủy)
 * @param cash              tiền thực thu đã xác minh, tiền hoàn cho khách và tiền thu thuần
 * @param invoicedRevenue   tổng giá trị hóa đơn bán đã phát hành trong kỳ
 * @param debt              thống kê công nợ phải thu hiện tại
 * @param inventory         số SKU tồn thấp và hết hàng hiện tại
 * @param dailyTrend        đơn hàng và tiền thu theo từng ngày trong kỳ
 * @param pendingWork       số việc đang chờ xử lý
 * @param topOverdueCustomers khách nợ quá hạn lớn nhất
 * @param lowStockItems     các SKU tồn khả dụng thấp nhất so với ngưỡng
 */
public record DashboardOverviewResponse(
        Period period,
        OrderKpi orders,
        CashKpi cash,
        AmountKpi invoicedRevenue,
        DebtDashboardStatsResponse debt,
        InventoryKpi inventory,
        List<DailyPoint> dailyTrend,
        PendingWork pendingWork,
        List<CustomerDebtSummaryResponse> topOverdueCustomers,
        List<LowStockItem> lowStockItems) {

    public record Period(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo) {}

    public record OrderKpi(long count, BigDecimal value, long previousCount, BigDecimal previousValue) {}

    public record CashKpi(BigDecimal collected, BigDecimal refunded, BigDecimal net,
                          BigDecimal previousCollected, BigDecimal previousRefunded, BigDecimal previousNet) {}

    public record AmountKpi(BigDecimal value, BigDecimal previousValue) {}

    public record InventoryKpi(long lowStockCount, long outOfStockCount) {}

    public record DailyPoint(LocalDate date, long orderCount, BigDecimal orderValue, BigDecimal collected) {}

    public record PendingWork(
            long ordersPendingConfirmation,
            long paymentsPendingVerification,
            long quotationsPendingApproval,
            long orderModificationRequestsPending,
            long creditProfileRequestsPending,
            long warrantyTicketsOpen,
            long deliveriesWithIssues,
            long purchaseOrdersAwaitingReceipt,
            long receiptsUnallocated) {}

    public record LowStockItem(UUID variantId, String sku, String productName, String variantName,
                               String warehouseCode, BigDecimal availableQty, BigDecimal minimumQty,
                               String stockStatus) {}
}
