package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.InventoryKpi;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.PendingWork;
import com.aquasuite.ims.dto.finance.response.DebtDashboardStatsResponse;
import com.aquasuite.ims.dto.finance.response.DebtOverviewResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.repository.dashboard.store.DashboardStatsStore;
import com.aquasuite.ims.repository.dashboard.store.DashboardStatsStore.CountAmount;
import com.aquasuite.ims.service.dashboard.impl.DashboardServiceImpl;
import com.aquasuite.ims.service.finance.CustomerDebtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {
    private static final ZoneOffset VN = ZoneOffset.ofHours(7);

    @Mock private DashboardStatsStore store;
    @Mock private CustomerDebtService customerDebtService;
    @InjectMocks private DashboardServiceImpl service;

    @Test
    void comparesWithPreviousPeriodOfSameLengthUsingVietnamDayBoundaries() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 10);
        OffsetDateTime curFrom = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, VN);
        OffsetDateTime curTo = OffsetDateTime.of(2026, 11, 11, 0, 0, 0, 0, VN);
        OffsetDateTime prevFrom = OffsetDateTime.of(2026, 10, 22, 0, 0, 0, 0, VN);

        when(store.orderTotals(curFrom, curTo)).thenReturn(new CountAmount(4, BigDecimal.valueOf(400)));
        when(store.orderTotals(prevFrom, curFrom)).thenReturn(new CountAmount(2, BigDecimal.valueOf(150)));
        when(store.verifiedReceipts(curFrom, curTo)).thenReturn(BigDecimal.valueOf(300));
        when(store.verifiedCustomerRefunds(curFrom, curTo)).thenReturn(BigDecimal.valueOf(50));
        when(store.verifiedReceipts(prevFrom, curFrom)).thenReturn(BigDecimal.valueOf(100));
        when(store.verifiedCustomerRefunds(prevFrom, curFrom)).thenReturn(BigDecimal.ZERO);
        when(store.issuedInvoiceTotal(curFrom, curTo)).thenReturn(BigDecimal.valueOf(250));
        when(store.issuedInvoiceTotal(prevFrom, curFrom)).thenReturn(BigDecimal.valueOf(90));
        when(store.stockAlertCounts()).thenReturn(new InventoryKpi(3, 1));
        when(store.dailyTrend(from, to, curFrom, curTo)).thenReturn(List.of());
        when(store.pendingWork()).thenReturn(new PendingWork(1, 2, 3, 4, 5, 6, 7, 8, 9));
        when(store.lowStockItems(anyInt())).thenReturn(List.of());
        DebtDashboardStatsResponse debtStats = DebtDashboardStatsResponse.builder()
                .totalOutstanding(BigDecimal.valueOf(999)).overdueCustomerCount(2).creditBlockedCustomerCount(1).build();
        when(customerDebtService.overview(5)).thenReturn(new DebtOverviewResponse(debtStats, List.of()));

        DashboardOverviewResponse result = service.overview(from, to);

        assertEquals(LocalDate.of(2026, 10, 22), result.period().previousFrom());
        assertEquals(LocalDate.of(2026, 10, 31), result.period().previousTo());
        assertEquals(4, result.orders().count());
        assertEquals(2, result.orders().previousCount());
        assertEquals(BigDecimal.valueOf(250), result.cash().net());
        assertEquals(BigDecimal.valueOf(100), result.cash().previousNet());
        assertEquals(BigDecimal.valueOf(250), result.invoicedRevenue().value());
        assertEquals(debtStats, result.debt());
        assertEquals(3, result.inventory().lowStockCount());
        assertEquals(9, result.pendingWork().receiptsUnallocated());
    }

    @Test
    void rejectsReversedRange() {
        assertThrows(AppException.class,
                () -> service.overview(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 1)));
        verifyNoInteractions(store, customerDebtService);
    }

    @Test
    void rejectsRangeLongerThanOneYear() {
        assertThrows(AppException.class,
                () -> service.overview(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2)));
        verifyNoInteractions(store, customerDebtService);
    }
}
