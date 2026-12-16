package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;
import com.aquasuite.ims.dto.finance.response.DebtDashboardStatsResponse;
import com.aquasuite.ims.dto.finance.response.DebtOverviewResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.repository.dashboard.DashboardRepository;
import com.aquasuite.ims.repository.dashboard.projection.CountAmountProjection;
import com.aquasuite.ims.repository.dashboard.projection.DailyOrderProjection;
import com.aquasuite.ims.repository.dashboard.projection.DailyReceiptProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryAlertCountsProjection;
import com.aquasuite.ims.repository.dashboard.projection.LowStockItemProjection;
import com.aquasuite.ims.repository.dashboard.projection.PendingWorkProjection;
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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {
    private static final ZoneOffset VN = ZoneOffset.ofHours(7);

    @Mock private DashboardRepository dashboardRepository;
    @Mock private CustomerDebtService customerDebtService;
    @InjectMocks private DashboardServiceImpl service;

    @Test
    void comparesWithPreviousPeriodOfSameLengthUsingVietnamDayBoundaries() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 3);
        OffsetDateTime curFrom = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, VN);
        OffsetDateTime curTo = OffsetDateTime.of(2026, 11, 4, 0, 0, 0, 0, VN);
        OffsetDateTime prevFrom = OffsetDateTime.of(2026, 10, 29, 0, 0, 0, 0, VN);

        UUID outOfStockVariantId = UUID.randomUUID();
        UUID lowStockVariantId = UUID.randomUUID();

        when(dashboardRepository.getOrderTotals(curFrom, curTo)).thenReturn(countAmount(4, BigDecimal.valueOf(400)));
        when(dashboardRepository.getOrderTotals(prevFrom, curFrom)).thenReturn(countAmount(2, BigDecimal.valueOf(150)));
        when(dashboardRepository.getVerifiedReceipts(curFrom, curTo)).thenReturn(BigDecimal.valueOf(300));
        when(dashboardRepository.getVerifiedCustomerRefunds(curFrom, curTo)).thenReturn(BigDecimal.valueOf(50));
        when(dashboardRepository.getVerifiedReceipts(prevFrom, curFrom)).thenReturn(BigDecimal.valueOf(100));
        when(dashboardRepository.getVerifiedCustomerRefunds(prevFrom, curFrom)).thenReturn(BigDecimal.ZERO);
        when(dashboardRepository.getIssuedInvoiceTotal(curFrom, curTo)).thenReturn(BigDecimal.valueOf(250));
        when(dashboardRepository.getIssuedInvoiceTotal(prevFrom, curFrom)).thenReturn(BigDecimal.valueOf(90));
        when(dashboardRepository.getStockAlertCounts()).thenReturn(inventoryAlerts(3, 1));
        when(dashboardRepository.getDailyOrders(curFrom, curTo)).thenReturn(List.of(
                dailyOrder(LocalDate.of(2026, 11, 1), 3, BigDecimal.valueOf(300)),
                dailyOrder(LocalDate.of(2026, 11, 3), 1, BigDecimal.valueOf(100))));
        when(dashboardRepository.getDailyReceipts(curFrom, curTo)).thenReturn(List.of(
                dailyReceipt(LocalDate.of(2026, 11, 2), BigDecimal.valueOf(200))));
        when(dashboardRepository.getPendingWork()).thenReturn(pendingWork(1, 2, 3, 4, 5, 6, 7, 8, 9));
        when(dashboardRepository.getLowStockItems(anyInt())).thenReturn(List.of(
                lowStockItem(outOfStockVariantId, "SKU-0", "Toilet", "White", "WH_MAIN", BigDecimal.ZERO, BigDecimal.valueOf(5)),
                lowStockItem(lowStockVariantId, "SKU-1", "Sink", "Ceramic", "WH_MAIN", BigDecimal.valueOf(2), BigDecimal.valueOf(5))));
        DebtDashboardStatsResponse debtStats = DebtDashboardStatsResponse.builder()
                .totalOutstanding(BigDecimal.valueOf(999)).overdueCustomerCount(2).creditBlockedCustomerCount(1).build();
        when(customerDebtService.overview(5)).thenReturn(new DebtOverviewResponse(debtStats, List.of()));

        DashboardOverviewResponse result = service.overview(from, to);

        assertEquals(LocalDate.of(2026, 10, 29), result.period().previousFrom());
        assertEquals(LocalDate.of(2026, 10, 31), result.period().previousTo());
        assertEquals(4, result.orders().count());
        assertEquals(2, result.orders().previousCount());
        assertEquals(BigDecimal.valueOf(250), result.cash().net());
        assertEquals(BigDecimal.valueOf(100), result.cash().previousNet());
        assertEquals(BigDecimal.valueOf(250), result.invoicedRevenue().value());
        assertEquals(debtStats, result.debt());
        assertEquals(3, result.inventory().lowStockCount());
        assertEquals(1, result.inventory().outOfStockCount());
        assertEquals(9, result.pendingWork().receiptsUnallocated());

        assertEquals(3, result.dailyTrend().size());
        assertEquals(3, result.dailyTrend().get(0).orderCount());
        assertEquals(BigDecimal.ZERO, result.dailyTrend().get(0).collected());
        assertEquals(0, result.dailyTrend().get(1).orderCount());
        assertEquals(BigDecimal.valueOf(200), result.dailyTrend().get(1).collected());
        assertEquals(1, result.dailyTrend().get(2).orderCount());

        assertEquals(2, result.lowStockItems().size());
        assertEquals("OUT_OF_STOCK", result.lowStockItems().get(0).stockStatus());
        assertEquals("LOW_STOCK", result.lowStockItems().get(1).stockStatus());
    }

    @Test
    void rejectsReversedRange() {
        assertThrows(AppException.class,
                () -> service.overview(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 1)));
        verifyNoInteractions(dashboardRepository, customerDebtService);
    }

    @Test
    void rejectsRangeLongerThanOneYear() {
        assertThrows(AppException.class,
                () -> service.overview(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2)));
        verifyNoInteractions(dashboardRepository, customerDebtService);
    }

    private static CountAmountProjection countAmount(long count, BigDecimal amount) {
        return new CountAmountProjection() {
            @Override public long getCount() { return count; }
            @Override public BigDecimal getAmount() { return amount; }
        };
    }

    private static DailyOrderProjection dailyOrder(LocalDate date, long count, BigDecimal value) {
        return new DailyOrderProjection() {
            @Override public LocalDate getDate() { return date; }
            @Override public long getOrderCount() { return count; }
            @Override public BigDecimal getOrderValue() { return value; }
        };
    }

    private static DailyReceiptProjection dailyReceipt(LocalDate date, BigDecimal collected) {
        return new DailyReceiptProjection() {
            @Override public LocalDate getDate() { return date; }
            @Override public BigDecimal getCollected() { return collected; }
        };
    }

    private static InventoryAlertCountsProjection inventoryAlerts(long lowStock, long outOfStock) {
        return new InventoryAlertCountsProjection() {
            @Override public long getLowStockCount() { return lowStock; }
            @Override public long getOutOfStockCount() { return outOfStock; }
        };
    }

    private static PendingWorkProjection pendingWork(
            long orders, long payments, long quotations, long mods, long credit,
            long warranty, long deliveries, long pos, long receipts) {
        return new PendingWorkProjection() {
            @Override public long getOrdersPendingConfirmation() { return orders; }
            @Override public long getPaymentsPendingVerification() { return payments; }
            @Override public long getQuotationsPendingApproval() { return quotations; }
            @Override public long getOrderModificationRequestsPending() { return mods; }
            @Override public long getCreditProfileRequestsPending() { return credit; }
            @Override public long getWarrantyTicketsOpen() { return warranty; }
            @Override public long getDeliveriesWithIssues() { return deliveries; }
            @Override public long getPurchaseOrdersAwaitingReceipt() { return pos; }
            @Override public long getReceiptsUnallocated() { return receipts; }
        };
    }

    private static LowStockItemProjection lowStockItem(
            UUID variantId, String sku, String productName, String variantName,
            String warehouseCode, BigDecimal availableQty, BigDecimal minimumQty) {
        return new LowStockItemProjection() {
            @Override public UUID getVariantId() { return variantId; }
            @Override public String getSku() { return sku; }
            @Override public String getProductName() { return productName; }
            @Override public String getVariantName() { return variantName; }
            @Override public String getWarehouseCode() { return warehouseCode; }
            @Override public BigDecimal getAvailableQty() { return availableQty; }
            @Override public BigDecimal getMinimumQty() { return minimumQty; }
        };
    }
}
