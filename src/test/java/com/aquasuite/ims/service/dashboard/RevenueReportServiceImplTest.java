package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.repository.dashboard.RevenueReportRepository;
import com.aquasuite.ims.repository.dashboard.projection.BrandRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.CategoryRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.DimensionRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.InvoiceRevenueSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.OrderRevenueSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.TimeBucketRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.TopProductRevenueProjection;
import com.aquasuite.ims.service.dashboard.export.RevenueReportExporter;
import com.aquasuite.ims.service.dashboard.impl.RevenueReportServiceImpl;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RevenueReportServiceImplTest {
    private static final ZoneOffset VN = ZoneOffset.ofHours(7);

    @Mock private RevenueReportRepository repository;
    @Mock private RevenueReportExporter revenueReportExporter;
    @InjectMocks private RevenueReportServiceImpl service;

    @Test
    void computesOrderBasisSummaryTrendSharesAndNormalizesPosChannel() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 3);
        OffsetDateTime curFrom = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, VN);
        OffsetDateTime curTo = OffsetDateTime.of(2026, 11, 4, 0, 0, 0, 0, VN);
        OffsetDateTime prevFrom = OffsetDateTime.of(2026, 10, 29, 0, 0, 0, 0, VN);

        UUID catA = UUID.randomUUID();
        UUID catB = UUID.randomUUID();
        UUID brandA = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();

        when(repository.getOrderSummary(curFrom, curTo, "COUNTER", null))
                .thenReturn(orderSummary(4, bd("1200"), bd("200"), bd("1000")));
        when(repository.getOrderSummary(prevFrom, curFrom, "COUNTER", null))
                .thenReturn(orderSummary(2, bd("500"), bd("0"), bd("500")));
        when(repository.getInvoiceSummary(curFrom, curTo, "COUNTER", null))
                .thenReturn(invoiceSummary(2, bd("700"), bd("70"), bd("770")));
        when(repository.getInvoiceSummary(prevFrom, curFrom, "COUNTER", null))
                .thenReturn(invoiceSummary(0, bd("0"), bd("0"), bd("0")));
        when(repository.getCollectedCash(curFrom, curTo, "COUNTER", null)).thenReturn(bd("900"));
        when(repository.getRefundedCash(curFrom, curTo, "COUNTER", null)).thenReturn(bd("100"));
        when(repository.getCollectedCash(prevFrom, curFrom, "COUNTER", null)).thenReturn(bd("400"));
        when(repository.getRefundedCash(prevFrom, curFrom, "COUNTER", null)).thenReturn(bd("0"));

        when(repository.getOrderTrend("day", curFrom, curTo, "COUNTER", null)).thenReturn(List.of(
                bucket(LocalDate.of(2026, 11, 1), 3, bd("700")),
                bucket(LocalDate.of(2026, 11, 3), 1, bd("300"))));
        when(repository.getInvoiceTrend("day", curFrom, curTo, "COUNTER", null)).thenReturn(List.of(
                bucket(LocalDate.of(2026, 11, 2), 2, bd("770"))));
        when(repository.getCollectedTrend("day", curFrom, curTo, "COUNTER", null)).thenReturn(List.of(
                bucket(LocalDate.of(2026, 11, 2), 1, bd("900"))));
        when(repository.getRefundTrend("day", curFrom, curTo, "COUNTER", null)).thenReturn(List.of(
                bucket(LocalDate.of(2026, 11, 3), 1, bd("100"))));

        when(repository.getOrderRevenueByChannel(curFrom, curTo, "COUNTER", null))
                .thenReturn(List.of(dimension("COUNTER", 4, bd("1000"))));
        when(repository.getOrderRevenueByOrderType(curFrom, curTo, "COUNTER", null))
                .thenReturn(List.of(dimension("RETAIL", 3, bd("750")), dimension("PROJECT", 1, bd("250"))));
        // Total item revenue across all categories = 800 + 200 = 1000
        when(repository.getOrderRevenueByCategory(curFrom, curTo, "COUNTER", null)).thenReturn(List.of(
                category(catA, "502", "Bồn cầu", 3, bd("5"), bd("800")),
                category(catB, "601", "Phụ kiện", 1, bd("2"), bd("200"))));
        when(repository.getOrderRevenueByBrand(curFrom, curTo, "COUNTER", null)).thenReturn(List.of(
                brand(brandA, "TOTO", "TOTO", 3, bd("5"), bd("800")),
                brand(null, "UNBRANDED", "Không xác định", 1, bd("2"), bd("200"))));
        // Top 1 SKU has revenue 600 -> share must be 60.00% (600 / 1000), NOT 100%!
        when(repository.getOrderTopProducts(curFrom, curTo, "COUNTER", null, 1)).thenReturn(List.of(
                topProduct(variantId, productId, "SKU-TOTO-W", "Bồn cầu CS886", "Trắng / 305mm",
                        "Trắng", "305mm", "Bồn cầu", "TOTO", bd("3"), 2, bd("600"))));

        RevenueReportResponse result = service.getRevenueReport(
                from, to, ReportGranularity.DAY, ReportRevenueBasis.ORDER, "pos", null, 1);

        assertEquals("COUNTER", result.filters().channel());
        assertEquals(1, result.filters().topLimit());
        assertEquals(4, result.summary().documentCount());
        assertEquals(new BigDecimal("100.00"), result.summary().revenueGrowthPercent());
        assertEquals(new BigDecimal("250.00"), result.summary().averageDocumentValue());
        assertEquals(bd("800"), result.summary().netCash());

        assertEquals(3, result.trend().size());
        assertEquals(bd("700"), result.trend().get(0).revenue());
        assertEquals(bd("0"), result.trend().get(1).revenue());
        assertEquals(bd("770"), result.trend().get(1).invoicedRevenue());
        assertEquals(bd("900"), result.trend().get(1).collectedCash());
        assertEquals(bd("100"), result.trend().get(2).refundedCash());

        assertEquals(new BigDecimal("75.00"), result.byOrderType().get(0).sharePercent());
        assertEquals(new BigDecimal("80.00"), result.byCategory().get(0).sharePercent());
        assertNull(result.byBrand().get(1).brandId());
        assertEquals(new BigDecimal("60.00"), result.topProducts().get(0).sharePercent());
        assertEquals("Trắng", result.topProducts().get(0).color());
        assertEquals("305mm", result.topProducts().get(0).size());
    }

    @Test
    void computesInvoiceBasisWithMonthBucketsAndZeroPreviousGrowthIsNull() {
        LocalDate from = LocalDate.of(2026, 1, 15);
        LocalDate to = LocalDate.of(2026, 3, 10);

        when(repository.getOrderSummary(any(), any(), eq(null), eq("PROJECT")))
                .thenReturn(orderSummary(0, bd("0"), bd("0"), bd("0")));
        when(repository.getInvoiceSummary(any(), any(), eq(null), eq("PROJECT")))
                .thenReturn(invoiceSummary(2, bd("1000"), bd("100"), bd("1100")))
                .thenReturn(invoiceSummary(0, bd("0"), bd("0"), bd("0")));
        when(repository.getCollectedCash(any(), any(), eq(null), eq("PROJECT"))).thenReturn(bd("0"));
        when(repository.getRefundedCash(any(), any(), eq(null), eq("PROJECT"))).thenReturn(bd("0"));
        when(repository.getInvoiceTrend(eq("month"), any(), any(), eq(null), eq("PROJECT")))
                .thenReturn(List.of(bucket(LocalDate.of(2026, 2, 1), 2, bd("1100"))));
        when(repository.getCollectedTrend(eq("month"), any(), any(), eq(null), eq("PROJECT"))).thenReturn(List.of());
        when(repository.getRefundTrend(eq("month"), any(), any(), eq(null), eq("PROJECT"))).thenReturn(List.of());
        when(repository.getInvoiceRevenueByChannel(any(), any(), eq(null), eq("PROJECT"))).thenReturn(List.of());
        when(repository.getInvoiceRevenueByOrderType(any(), any(), eq(null), eq("PROJECT"))).thenReturn(List.of());
        when(repository.getInvoiceRevenueByCategory(any(), any(), eq(null), eq("PROJECT"))).thenReturn(List.of());
        when(repository.getInvoiceRevenueByBrand(any(), any(), eq(null), eq("PROJECT"))).thenReturn(List.of());
        when(repository.getInvoiceTopProducts(any(), any(), eq(null), eq("PROJECT"), anyInt())).thenReturn(List.of());

        RevenueReportResponse result = service.getRevenueReport(
                from, to, ReportGranularity.MONTH, ReportRevenueBasis.INVOICE, "ALL", "project", null);

        assertEquals(ReportRevenueBasis.INVOICE, result.period().basis());
        assertNull(result.filters().channel());
        assertEquals("PROJECT", result.filters().orderType());
        assertEquals(2, result.summary().documentCount());
        assertEquals(bd("1100"), result.summary().primaryRevenue());
        assertNull(result.summary().revenueGrowthPercent());
        assertEquals(3, result.trend().size());
        assertEquals("2026-01", result.trend().get(0).label());
        assertEquals(LocalDate.of(2026, 1, 15), result.trend().get(0).bucketStart());
        assertEquals("2026-02", result.trend().get(1).label());
        assertEquals(bd("1100"), result.trend().get(1).revenue());
        assertEquals("2026-03", result.trend().get(2).label());
        assertEquals(LocalDate.of(2026, 3, 10), result.trend().get(2).bucketEnd());

        verify(repository).getInvoiceTopProducts(any(), any(), eq(null), eq("PROJECT"), eq(10));
    }

    @Test
    void rejectsInvalidFiltersAndDateRanges() {
        assertThrows(AppException.class, () -> service.getRevenueReport(
                LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 1), null, null, null, null, null));
        assertThrows(AppException.class, () -> service.getRevenueReport(
                LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2), ReportGranularity.DAY, null, null, null, null));
        assertThrows(AppException.class, () -> service.getRevenueReport(
                LocalDate.of(2024, 1, 1), LocalDate.of(2026, 2, 1), ReportGranularity.MONTH, null, null, null, null));
        assertThrows(AppException.class, () -> service.getRevenueReport(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2), null, null, "SHOPEE", null, null));
        assertThrows(AppException.class, () -> service.getRevenueReport(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2), null, null, null, "WHOLESALE", null));
        assertThrows(AppException.class, () -> service.getRevenueReport(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2), null, null, null, null, 0));
        assertThrows(AppException.class, () -> service.getRevenueReport(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2), null, null, null, null, 51));
        verifyNoInteractions(repository);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private static OrderRevenueSummaryProjection orderSummary(
            long count, BigDecimal gross, BigDecimal discount, BigDecimal total) {
        return new OrderRevenueSummaryProjection() {
            @Override public long getOrderCount() { return count; }
            @Override public BigDecimal getGrossSales() { return gross; }
            @Override public BigDecimal getDiscountAmount() { return discount; }
            @Override public BigDecimal getTotalRevenue() { return total; }
        };
    }

    private static InvoiceRevenueSummaryProjection invoiceSummary(
            long count, BigDecimal subtotal, BigDecimal tax, BigDecimal total) {
        return new InvoiceRevenueSummaryProjection() {
            @Override public long getInvoiceCount() { return count; }
            @Override public BigDecimal getSubtotal() { return subtotal; }
            @Override public BigDecimal getTaxAmount() { return tax; }
            @Override public BigDecimal getTotalRevenue() { return total; }
        };
    }

    private static TimeBucketRevenueProjection bucket(LocalDate date, long count, BigDecimal amount) {
        return new TimeBucketRevenueProjection() {
            @Override public LocalDate getBucketDate() { return date; }
            @Override public long getDocumentCount() { return count; }
            @Override public BigDecimal getAmount() { return amount; }
        };
    }

    private static DimensionRevenueProjection dimension(String key, long count, BigDecimal revenue) {
        return new DimensionRevenueProjection() {
            @Override public String getDimensionKey() { return key; }
            @Override public long getDocumentCount() { return count; }
            @Override public BigDecimal getRevenue() { return revenue; }
        };
    }

    private static CategoryRevenueProjection category(
            UUID id, String code, String name, long count, BigDecimal qty, BigDecimal revenue) {
        return new CategoryRevenueProjection() {
            @Override public UUID getCategoryId() { return id; }
            @Override public String getCategoryCode() { return code; }
            @Override public String getCategoryName() { return name; }
            @Override public long getDocumentCount() { return count; }
            @Override public BigDecimal getQuantitySold() { return qty; }
            @Override public BigDecimal getRevenue() { return revenue; }
        };
    }

    private static BrandRevenueProjection brand(
            UUID id, String code, String name, long count, BigDecimal qty, BigDecimal revenue) {
        return new BrandRevenueProjection() {
            @Override public UUID getBrandId() { return id; }
            @Override public String getBrandCode() { return code; }
            @Override public String getBrandName() { return name; }
            @Override public long getDocumentCount() { return count; }
            @Override public BigDecimal getQuantitySold() { return qty; }
            @Override public BigDecimal getRevenue() { return revenue; }
        };
    }

    private static TopProductRevenueProjection topProduct(
            UUID variantId, UUID productId, String sku, String productName, String variantName,
            String color, String size, String categoryName, String brandName,
            BigDecimal qty, long count, BigDecimal revenue) {
        return new TopProductRevenueProjection() {
            @Override public UUID getVariantId() { return variantId; }
            @Override public UUID getProductId() { return productId; }
            @Override public String getSku() { return sku; }
            @Override public String getProductName() { return productName; }
            @Override public String getVariantName() { return variantName; }
            @Override public String getColor() { return color; }
            @Override public String getSize() { return size; }
            @Override public String getCategoryName() { return categoryName; }
            @Override public String getBrandName() { return brandName; }
            @Override public BigDecimal getQuantitySold() { return qty; }
            @Override public long getDocumentCount() { return count; }
            @Override public BigDecimal getRevenue() { return revenue; }
        };
    }
}
