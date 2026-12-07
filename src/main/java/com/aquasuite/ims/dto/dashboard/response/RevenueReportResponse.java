package com.aquasuite.ims.dto.dashboard.response;

import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Dữ liệu báo cáo phân tích doanh thu theo thời gian, kênh bán, loại đơn, danh mục, thương hiệu và top SKU.
 * Mọi khoảng thời gian được tính theo múi giờ Việt Nam (Asia/Ho_Chi_Minh).
 */
public record RevenueReportResponse(
        Period period,
        Filters filters,
        Summary summary,
        List<TrendPoint> trend,
        List<ChannelBreakdown> byChannel,
        List<OrderTypeBreakdown> byOrderType,
        List<CategoryBreakdown> byCategory,
        List<BrandBreakdown> byBrand,
        List<TopProductItem> topProducts) {

    public record Period(
            LocalDate from,
            LocalDate to,
            LocalDate previousFrom,
            LocalDate previousTo,
            ReportGranularity granularity,
            ReportRevenueBasis basis) {}

    public record Filters(String channel, String orderType, int topLimit) {}

    public record Summary(
            long documentCount,
            long previousDocumentCount,
            BigDecimal documentCountGrowthPercent,
            BigDecimal primaryRevenue,
            BigDecimal previousPrimaryRevenue,
            BigDecimal revenueGrowthPercent,
            BigDecimal averageDocumentValue,
            BigDecimal previousAverageDocumentValue,
            long confirmedOrderCount,
            BigDecimal grossOrderSales,
            BigDecimal orderDiscountAmount,
            BigDecimal confirmedOrderRevenue,
            long issuedInvoiceCount,
            BigDecimal invoicedSubtotal,
            BigDecimal invoicedTaxAmount,
            BigDecimal invoicedRevenue,
            BigDecimal collectedCash,
            BigDecimal refundedCash,
            BigDecimal netCash,
            BigDecimal previousNetCash) {}

    public record TrendPoint(
            LocalDate bucketStart,
            LocalDate bucketEnd,
            String label,
            long documentCount,
            BigDecimal revenue,
            BigDecimal invoicedRevenue,
            BigDecimal collectedCash,
            BigDecimal refundedCash) {}

    public record ChannelBreakdown(
            String channel,
            long documentCount,
            BigDecimal revenue,
            BigDecimal sharePercent,
            BigDecimal averageDocumentValue) {}

    public record OrderTypeBreakdown(
            String orderType,
            long documentCount,
            BigDecimal revenue,
            BigDecimal sharePercent,
            BigDecimal averageDocumentValue) {}

    public record CategoryBreakdown(
            UUID categoryId,
            String categoryCode,
            String categoryName,
            long documentCount,
            BigDecimal quantitySold,
            BigDecimal revenue,
            BigDecimal sharePercent) {}

    public record BrandBreakdown(
            UUID brandId,
            String brandCode,
            String brandName,
            long documentCount,
            BigDecimal quantitySold,
            BigDecimal revenue,
            BigDecimal sharePercent) {}

    public record TopProductItem(
            UUID variantId,
            UUID productId,
            String sku,
            String productName,
            String variantName,
            String color,
            String size,
            String categoryName,
            String brandName,
            BigDecimal quantitySold,
            long documentCount,
            BigDecimal revenue,
            BigDecimal sharePercent) {}
}
