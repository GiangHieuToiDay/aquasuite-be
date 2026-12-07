package com.aquasuite.ims.service.dashboard.impl;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.AmountKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.CashKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.DailyPoint;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.InventoryKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.LowStockItem;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.OrderKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.PendingWork;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.Period;
import com.aquasuite.ims.dto.finance.response.DebtOverviewResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.repository.dashboard.DashboardRepository;
import com.aquasuite.ims.repository.dashboard.projection.CountAmountProjection;
import com.aquasuite.ims.repository.dashboard.projection.DailyOrderProjection;
import com.aquasuite.ims.repository.dashboard.projection.DailyReceiptProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryAlertCountsProjection;
import com.aquasuite.ims.repository.dashboard.projection.LowStockItemProjection;
import com.aquasuite.ims.repository.dashboard.projection.PendingWorkProjection;
import com.aquasuite.ims.service.dashboard.DashboardService;
import com.aquasuite.ims.service.finance.CustomerDebtService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {
    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int MAX_RANGE_DAYS = 366;
    static final int TOP_OVERDUE_LIMIT = 5;
    static final int LOW_STOCK_LIMIT = 10;

    private final DashboardRepository dashboardRepository;
    private final CustomerDebtService customerDebtService;

    @Override
    @Transactional(readOnly = true)
    public DashboardOverviewResponse overview(LocalDate from, LocalDate to) {
        LocalDate end = to != null ? to : LocalDate.now(VIETNAM_ZONE);
        LocalDate start = from != null ? from : end.withDayOfMonth(1);
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days < 1 || days > MAX_RANGE_DAYS) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        LocalDate previousEnd = start.minusDays(1);
        LocalDate previousStart = previousEnd.minusDays(days - 1);

        OffsetDateTime currentFrom = startOf(start);
        OffsetDateTime currentTo = startOf(end.plusDays(1));
        OffsetDateTime previousFrom = startOf(previousStart);

        CountAmountProjection orders = dashboardRepository.getOrderTotals(currentFrom, currentTo);
        CountAmountProjection previousOrders = dashboardRepository.getOrderTotals(previousFrom, currentFrom);

        BigDecimal collected = zeroIfNull(dashboardRepository.getVerifiedReceipts(currentFrom, currentTo));
        BigDecimal refunded = zeroIfNull(dashboardRepository.getVerifiedCustomerRefunds(currentFrom, currentTo));
        BigDecimal previousCollected = zeroIfNull(dashboardRepository.getVerifiedReceipts(previousFrom, currentFrom));
        BigDecimal previousRefunded = zeroIfNull(dashboardRepository.getVerifiedCustomerRefunds(previousFrom, currentFrom));

        BigDecimal invoiced = zeroIfNull(dashboardRepository.getIssuedInvoiceTotal(currentFrom, currentTo));
        BigDecimal previousInvoiced = zeroIfNull(dashboardRepository.getIssuedInvoiceTotal(previousFrom, currentFrom));

        DebtOverviewResponse debt = customerDebtService.overview(TOP_OVERDUE_LIMIT);

        return new DashboardOverviewResponse(
                new Period(start, end, previousStart, previousEnd),
                new OrderKpi(
                        orders != null ? orders.getCount() : 0L,
                        orders != null ? zeroIfNull(orders.getAmount()) : BigDecimal.ZERO,
                        previousOrders != null ? previousOrders.getCount() : 0L,
                        previousOrders != null ? zeroIfNull(previousOrders.getAmount()) : BigDecimal.ZERO),
                new CashKpi(collected, refunded, collected.subtract(refunded),
                        previousCollected, previousRefunded, previousCollected.subtract(previousRefunded)),
                new AmountKpi(invoiced, previousInvoiced),
                debt.stats(),
                mapInventoryKpi(dashboardRepository.getStockAlertCounts()),
                buildDailyTrend(start, end, currentFrom, currentTo),
                mapPendingWork(dashboardRepository.getPendingWork()),
                debt.topOverdueCustomers(),
                mapLowStockItems(dashboardRepository.getLowStockItems(LOW_STOCK_LIMIT)));
    }

    private List<DailyPoint> buildDailyTrend(
            LocalDate fromDate, LocalDate toDate, OffsetDateTime from, OffsetDateTime to) {
        Map<LocalDate, DailyOrderProjection> ordersByDate = dashboardRepository.getDailyOrders(from, to).stream()
                .collect(Collectors.toMap(DailyOrderProjection::getDate, Function.identity()));
        Map<LocalDate, BigDecimal> receiptsByDate = dashboardRepository.getDailyReceipts(from, to).stream()
                .collect(Collectors.toMap(DailyReceiptProjection::getDate, r -> zeroIfNull(r.getCollected())));

        return fromDate.datesUntil(toDate.plusDays(1)).map(date -> {
            DailyOrderProjection order = ordersByDate.get(date);
            long count = order != null ? order.getOrderCount() : 0L;
            BigDecimal value = order != null ? zeroIfNull(order.getOrderValue()) : BigDecimal.ZERO;
            BigDecimal collected = receiptsByDate.getOrDefault(date, BigDecimal.ZERO);
            return new DailyPoint(date, count, value, collected);
        }).toList();
    }

    private static InventoryKpi mapInventoryKpi(InventoryAlertCountsProjection projection) {
        if (projection == null) {
            return new InventoryKpi(0L, 0L);
        }
        return new InventoryKpi(projection.getLowStockCount(), projection.getOutOfStockCount());
    }

    private static PendingWork mapPendingWork(PendingWorkProjection p) {
        if (p == null) {
            return new PendingWork(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
        }
        return new PendingWork(
                p.getOrdersPendingConfirmation(),
                p.getPaymentsPendingVerification(),
                p.getQuotationsPendingApproval(),
                p.getOrderModificationRequestsPending(),
                p.getCreditProfileRequestsPending(),
                p.getWarrantyTicketsOpen(),
                p.getDeliveriesWithIssues(),
                p.getPurchaseOrdersAwaitingReceipt(),
                p.getReceiptsUnallocated());
    }

    private static List<LowStockItem> mapLowStockItems(List<LowStockItemProjection> projections) {
        if (projections == null || projections.isEmpty()) {
            return List.of();
        }
        return projections.stream().map(item -> {
            BigDecimal available = zeroIfNull(item.getAvailableQty());
            return new LowStockItem(
                    item.getVariantId(),
                    item.getSku(),
                    item.getProductName(),
                    item.getVariantName(),
                    item.getWarehouseCode(),
                    available,
                    zeroIfNull(item.getMinimumQty()),
                    available.signum() <= 0 ? "OUT_OF_STOCK" : "LOW_STOCK");
        }).toList();
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(VIETNAM_ZONE).toOffsetDateTime();
    }
}
