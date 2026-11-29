package com.aquasuite.ims.service.dashboard.impl;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.AmountKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.CashKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.OrderKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.Period;
import com.aquasuite.ims.dto.finance.response.DebtOverviewResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.repository.dashboard.store.DashboardStatsStore;
import com.aquasuite.ims.repository.dashboard.store.DashboardStatsStore.CountAmount;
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

@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {
    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int MAX_RANGE_DAYS = 366;
    static final int TOP_OVERDUE_LIMIT = 5;
    static final int LOW_STOCK_LIMIT = 10;

    private final DashboardStatsStore store;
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

        CountAmount orders = store.orderTotals(currentFrom, currentTo);
        CountAmount previousOrders = store.orderTotals(previousFrom, currentFrom);

        BigDecimal collected = store.verifiedReceipts(currentFrom, currentTo);
        BigDecimal refunded = store.verifiedCustomerRefunds(currentFrom, currentTo);
        BigDecimal previousCollected = store.verifiedReceipts(previousFrom, currentFrom);
        BigDecimal previousRefunded = store.verifiedCustomerRefunds(previousFrom, currentFrom);

        DebtOverviewResponse debt = customerDebtService.overview(TOP_OVERDUE_LIMIT);

        return new DashboardOverviewResponse(
                new Period(start, end, previousStart, previousEnd),
                new OrderKpi(orders.count(), orders.amount(), previousOrders.count(), previousOrders.amount()),
                new CashKpi(collected, refunded, collected.subtract(refunded),
                        previousCollected, previousRefunded, previousCollected.subtract(previousRefunded)),
                new AmountKpi(store.issuedInvoiceTotal(currentFrom, currentTo),
                        store.issuedInvoiceTotal(previousFrom, currentFrom)),
                debt.stats(),
                store.stockAlertCounts(),
                store.dailyTrend(start, end, currentFrom, currentTo),
                store.pendingWork(),
                debt.topOverdueCustomers(),
                store.lowStockItems(LOW_STOCK_LIMIT));
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(VIETNAM_ZONE).toOffsetDateTime();
    }
}
