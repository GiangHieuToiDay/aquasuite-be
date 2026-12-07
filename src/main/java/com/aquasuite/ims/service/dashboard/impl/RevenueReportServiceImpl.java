package com.aquasuite.ims.service.dashboard.impl;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.BrandBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.CategoryBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.ChannelBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Filters;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.OrderTypeBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Period;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Summary;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.TopProductItem;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.TrendPoint;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.repository.dashboard.RevenueReportRepository;
import com.aquasuite.ims.repository.dashboard.projection.BrandRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.CategoryRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.DimensionRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.InvoiceRevenueSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.OrderRevenueSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.TimeBucketRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.TopProductRevenueProjection;
import com.aquasuite.ims.service.dashboard.RevenueReportService;
import com.aquasuite.ims.service.dashboard.export.RevenueReportExporter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RevenueReportServiceImpl implements RevenueReportService {
    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int MAX_DAYS_SHORT_GRANULARITY = 366;
    static final int MAX_DAYS_MONTH_GRANULARITY = 731;
    static final int DEFAULT_TOP_LIMIT = 10;
    static final int MAX_TOP_LIMIT = 50;

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal ZERO_TWO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final RevenueReportRepository revenueReportRepository;
    private final RevenueReportExporter revenueReportExporter;

    @Override
    @Transactional(readOnly = true)
    public ExportedReportFile exportRevenueReport(
            LocalDate from,
            LocalDate to,
            ReportGranularity granularity,
            ReportRevenueBasis basis,
            String channel,
            String orderType,
            Integer topLimit,
            ReportExportFormat format) {
        ReportExportFormat resolvedFormat = format != null ? format : ReportExportFormat.XLSX;
        RevenueReportResponse report = getRevenueReport(
                from, to, granularity, basis, channel, orderType, topLimit);
        return revenueReportExporter.export(report, resolvedFormat);
    }

    @Override
    @Transactional(readOnly = true)
    public RevenueReportResponse getRevenueReport(
            LocalDate from,
            LocalDate to,
            ReportGranularity granularity,
            ReportRevenueBasis basis,
            String channel,
            String orderType,
            Integer topLimit) {

        ReportGranularity resolvedGranularity = granularity != null ? granularity : ReportGranularity.DAY;
        ReportRevenueBasis resolvedBasis = basis != null ? basis : ReportRevenueBasis.ORDER;
        String normalizedChannel = normalizeChannel(channel);
        String normalizedOrderType = normalizeOrderType(orderType);
        int resolvedTopLimit = resolveTopLimit(topLimit);

        LocalDate end = to != null ? to : LocalDate.now(VIETNAM_ZONE);
        LocalDate start = from != null ? from : end.withDayOfMonth(1);
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        int maxDays = resolvedGranularity == ReportGranularity.MONTH
                ? MAX_DAYS_MONTH_GRANULARITY
                : MAX_DAYS_SHORT_GRANULARITY;
        if (days < 1 || days > maxDays) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }

        LocalDate previousEnd = start.minusDays(1);
        LocalDate previousStart = previousEnd.minusDays(days - 1);

        OffsetDateTime currentFrom = startOf(start);
        OffsetDateTime currentTo = startOf(end.plusDays(1));
        OffsetDateTime previousFrom = startOf(previousStart);

        // 1. Summary KPI (current & previous)
        OrderRevenueSummaryProjection curOrder = revenueReportRepository.getOrderSummary(
                currentFrom, currentTo, normalizedChannel, normalizedOrderType);
        OrderRevenueSummaryProjection prevOrder = revenueReportRepository.getOrderSummary(
                previousFrom, currentFrom, normalizedChannel, normalizedOrderType);

        InvoiceRevenueSummaryProjection curInvoice = revenueReportRepository.getInvoiceSummary(
                currentFrom, currentTo, normalizedChannel, normalizedOrderType);
        InvoiceRevenueSummaryProjection prevInvoice = revenueReportRepository.getInvoiceSummary(
                previousFrom, currentFrom, normalizedChannel, normalizedOrderType);

        BigDecimal collectedCash = zeroIfNull(revenueReportRepository.getCollectedCash(
                currentFrom, currentTo, normalizedChannel, normalizedOrderType));
        BigDecimal refundedCash = zeroIfNull(revenueReportRepository.getRefundedCash(
                currentFrom, currentTo, normalizedChannel, normalizedOrderType));
        BigDecimal prevCollected = zeroIfNull(revenueReportRepository.getCollectedCash(
                previousFrom, currentFrom, normalizedChannel, normalizedOrderType));
        BigDecimal prevRefunded = zeroIfNull(revenueReportRepository.getRefundedCash(
                previousFrom, currentFrom, normalizedChannel, normalizedOrderType));

        Summary summary = buildSummary(
                resolvedBasis, curOrder, prevOrder, curInvoice, prevInvoice,
                collectedCash, refundedCash, prevCollected.subtract(prevRefunded));

        // 2. Time-series trend
        List<TrendPoint> trend = buildTrend(
                start, end, currentFrom, currentTo, resolvedGranularity, resolvedBasis,
                normalizedChannel, normalizedOrderType);

        // 3. Breakdowns by basis (ORDER vs INVOICE)
        List<DimensionRevenueProjection> channelRows = resolvedBasis == ReportRevenueBasis.ORDER
                ? revenueReportRepository.getOrderRevenueByChannel(currentFrom, currentTo, normalizedChannel, normalizedOrderType)
                : revenueReportRepository.getInvoiceRevenueByChannel(currentFrom, currentTo, normalizedChannel, normalizedOrderType);

        List<DimensionRevenueProjection> orderTypeRows = resolvedBasis == ReportRevenueBasis.ORDER
                ? revenueReportRepository.getOrderRevenueByOrderType(currentFrom, currentTo, normalizedChannel, normalizedOrderType)
                : revenueReportRepository.getInvoiceRevenueByOrderType(currentFrom, currentTo, normalizedChannel, normalizedOrderType);

        List<CategoryRevenueProjection> categoryRows = resolvedBasis == ReportRevenueBasis.ORDER
                ? revenueReportRepository.getOrderRevenueByCategory(currentFrom, currentTo, normalizedChannel, normalizedOrderType)
                : revenueReportRepository.getInvoiceRevenueByCategory(currentFrom, currentTo, normalizedChannel, normalizedOrderType);

        List<BrandRevenueProjection> brandRows = resolvedBasis == ReportRevenueBasis.ORDER
                ? revenueReportRepository.getOrderRevenueByBrand(currentFrom, currentTo, normalizedChannel, normalizedOrderType)
                : revenueReportRepository.getInvoiceRevenueByBrand(currentFrom, currentTo, normalizedChannel, normalizedOrderType);

        List<TopProductRevenueProjection> topProductRows = resolvedBasis == ReportRevenueBasis.ORDER
                ? revenueReportRepository.getOrderTopProducts(currentFrom, currentTo, normalizedChannel, normalizedOrderType, resolvedTopLimit)
                : revenueReportRepository.getInvoiceTopProducts(currentFrom, currentTo, normalizedChannel, normalizedOrderType, resolvedTopLimit);

        BigDecimal totalChannelRevenue = sumDimensionRevenue(channelRows);
        BigDecimal totalOrderTypeRevenue = sumDimensionRevenue(orderTypeRows);
        BigDecimal totalItemRevenue = categoryRows.stream()
                .map(r -> zeroIfNull(r.getRevenue()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new RevenueReportResponse(
                new Period(start, end, previousStart, previousEnd, resolvedGranularity, resolvedBasis),
                new Filters(normalizedChannel, normalizedOrderType, resolvedTopLimit),
                summary,
                trend,
                mapChannels(channelRows, totalChannelRevenue),
                mapOrderTypes(orderTypeRows, totalOrderTypeRevenue),
                mapCategories(categoryRows, totalItemRevenue),
                mapBrands(brandRows, totalItemRevenue),
                mapTopProducts(topProductRows, totalItemRevenue));
    }

    private Summary buildSummary(
            ReportRevenueBasis basis,
            OrderRevenueSummaryProjection curOrder,
            OrderRevenueSummaryProjection prevOrder,
            InvoiceRevenueSummaryProjection curInvoice,
            InvoiceRevenueSummaryProjection prevInvoice,
            BigDecimal collectedCash,
            BigDecimal refundedCash,
            BigDecimal prevNetCash) {

        long curOrderCount = curOrder != null ? curOrder.getOrderCount() : 0L;
        BigDecimal curGrossSales = curOrder != null ? zeroIfNull(curOrder.getGrossSales()) : BigDecimal.ZERO;
        BigDecimal curOrderDiscount = curOrder != null ? zeroIfNull(curOrder.getDiscountAmount()) : BigDecimal.ZERO;
        BigDecimal curOrderRevenue = curOrder != null ? zeroIfNull(curOrder.getTotalRevenue()) : BigDecimal.ZERO;
        long prevOrderCount = prevOrder != null ? prevOrder.getOrderCount() : 0L;
        BigDecimal prevOrderRevenue = prevOrder != null ? zeroIfNull(prevOrder.getTotalRevenue()) : BigDecimal.ZERO;

        long curInvoiceCount = curInvoice != null ? curInvoice.getInvoiceCount() : 0L;
        BigDecimal curInvSubtotal = curInvoice != null ? zeroIfNull(curInvoice.getSubtotal()) : BigDecimal.ZERO;
        BigDecimal curInvTax = curInvoice != null ? zeroIfNull(curInvoice.getTaxAmount()) : BigDecimal.ZERO;
        BigDecimal curInvRevenue = curInvoice != null ? zeroIfNull(curInvoice.getTotalRevenue()) : BigDecimal.ZERO;
        long prevInvoiceCount = prevInvoice != null ? prevInvoice.getInvoiceCount() : 0L;
        BigDecimal prevInvRevenue = prevInvoice != null ? zeroIfNull(prevInvoice.getTotalRevenue()) : BigDecimal.ZERO;

        long docCount = basis == ReportRevenueBasis.ORDER ? curOrderCount : curInvoiceCount;
        long prevDocCount = basis == ReportRevenueBasis.ORDER ? prevOrderCount : prevInvoiceCount;
        BigDecimal primaryRevenue = basis == ReportRevenueBasis.ORDER ? curOrderRevenue : curInvRevenue;
        BigDecimal prevPrimaryRevenue = basis == ReportRevenueBasis.ORDER ? prevOrderRevenue : prevInvRevenue;

        return new Summary(
                docCount,
                prevDocCount,
                growthPercent(BigDecimal.valueOf(docCount), BigDecimal.valueOf(prevDocCount)),
                primaryRevenue,
                prevPrimaryRevenue,
                growthPercent(primaryRevenue, prevPrimaryRevenue),
                average(primaryRevenue, docCount),
                average(prevPrimaryRevenue, prevDocCount),
                curOrderCount,
                curGrossSales,
                curOrderDiscount,
                curOrderRevenue,
                curInvoiceCount,
                curInvSubtotal,
                curInvTax,
                curInvRevenue,
                collectedCash,
                refundedCash,
                collectedCash.subtract(refundedCash),
                prevNetCash);
    }

    private List<TrendPoint> buildTrend(
            LocalDate start,
            LocalDate end,
            OffsetDateTime currentFrom,
            OffsetDateTime currentTo,
            ReportGranularity granularity,
            ReportRevenueBasis basis,
            String channel,
            String orderType) {

        String unit = granularity.postgresUnit();
        Map<LocalDate, TimeBucketRevenueProjection> primaryByBucket = (basis == ReportRevenueBasis.ORDER
                ? revenueReportRepository.getOrderTrend(unit, currentFrom, currentTo, channel, orderType)
                : revenueReportRepository.getInvoiceTrend(unit, currentFrom, currentTo, channel, orderType))
                .stream()
                .collect(Collectors.toMap(TimeBucketRevenueProjection::getBucketDate, Function.identity()));

        Map<LocalDate, TimeBucketRevenueProjection> invoiceByBucket = basis == ReportRevenueBasis.INVOICE
                ? primaryByBucket
                : revenueReportRepository.getInvoiceTrend(unit, currentFrom, currentTo, channel, orderType)
                        .stream()
                        .collect(Collectors.toMap(TimeBucketRevenueProjection::getBucketDate, Function.identity()));

        Map<LocalDate, BigDecimal> collectedByBucket = revenueReportRepository
                .getCollectedTrend(unit, currentFrom, currentTo, channel, orderType).stream()
                .collect(Collectors.toMap(TimeBucketRevenueProjection::getBucketDate, r -> zeroIfNull(r.getAmount())));

        Map<LocalDate, BigDecimal> refundByBucket = revenueReportRepository
                .getRefundTrend(unit, currentFrom, currentTo, channel, orderType).stream()
                .collect(Collectors.toMap(TimeBucketRevenueProjection::getBucketDate, r -> zeroIfNull(r.getAmount())));

        List<TrendPoint> points = new ArrayList<>();
        for (BucketRange bucket : enumerateBuckets(start, end, granularity)) {
            TimeBucketRevenueProjection primary = primaryByBucket.get(bucket.key());
            TimeBucketRevenueProjection inv = invoiceByBucket.get(bucket.key());
            points.add(new TrendPoint(
                    bucket.bucketStart(),
                    bucket.bucketEnd(),
                    bucket.label(),
                    primary != null ? primary.getDocumentCount() : 0L,
                    primary != null ? zeroIfNull(primary.getAmount()) : BigDecimal.ZERO,
                    inv != null ? zeroIfNull(inv.getAmount()) : BigDecimal.ZERO,
                    collectedByBucket.getOrDefault(bucket.key(), BigDecimal.ZERO),
                    refundByBucket.getOrDefault(bucket.key(), BigDecimal.ZERO)));
        }
        return points;
    }

    private static List<BucketRange> enumerateBuckets(LocalDate start, LocalDate end, ReportGranularity granularity) {
        List<BucketRange> buckets = new ArrayList<>();
        switch (granularity) {
            case DAY -> {
                for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                    buckets.add(new BucketRange(d, d, d, d.toString()));
                }
            }
            case WEEK -> {
                LocalDate monday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                while (!monday.isAfter(end)) {
                    LocalDate bucketStart = monday.isBefore(start) ? start : monday;
                    LocalDate sunday = monday.plusDays(6);
                    LocalDate bucketEnd = sunday.isAfter(end) ? end : sunday;
                    buckets.add(new BucketRange(monday, bucketStart, bucketEnd, bucketStart + " .. " + bucketEnd));
                    monday = monday.plusWeeks(1);
                }
            }
            case MONTH -> {
                LocalDate first = start.withDayOfMonth(1);
                while (!first.isAfter(end)) {
                    LocalDate bucketStart = first.isBefore(start) ? start : first;
                    LocalDate lastDay = first.withDayOfMonth(first.lengthOfMonth());
                    LocalDate bucketEnd = lastDay.isAfter(end) ? end : lastDay;
                    buckets.add(new BucketRange(first, bucketStart, bucketEnd, YearMonth.from(first).toString()));
                    first = first.plusMonths(1);
                }
            }
        }
        return buckets;
    }

    private static List<ChannelBreakdown> mapChannels(List<DimensionRevenueProjection> rows, BigDecimal total) {
        return rows.stream().map(r -> {
            BigDecimal revenue = zeroIfNull(r.getRevenue());
            return new ChannelBreakdown(
                    r.getDimensionKey(),
                    r.getDocumentCount(),
                    revenue,
                    sharePercent(revenue, total),
                    average(revenue, r.getDocumentCount()));
        }).toList();
    }

    private static List<OrderTypeBreakdown> mapOrderTypes(List<DimensionRevenueProjection> rows, BigDecimal total) {
        return rows.stream().map(r -> {
            BigDecimal revenue = zeroIfNull(r.getRevenue());
            return new OrderTypeBreakdown(
                    r.getDimensionKey(),
                    r.getDocumentCount(),
                    revenue,
                    sharePercent(revenue, total),
                    average(revenue, r.getDocumentCount()));
        }).toList();
    }

    private static List<CategoryBreakdown> mapCategories(List<CategoryRevenueProjection> rows, BigDecimal total) {
        return rows.stream().map(r -> {
            BigDecimal revenue = zeroIfNull(r.getRevenue());
            return new CategoryBreakdown(
                    r.getCategoryId(),
                    r.getCategoryCode(),
                    r.getCategoryName(),
                    r.getDocumentCount(),
                    zeroIfNull(r.getQuantitySold()),
                    revenue,
                    sharePercent(revenue, total));
        }).toList();
    }

    private static List<BrandBreakdown> mapBrands(List<BrandRevenueProjection> rows, BigDecimal total) {
        return rows.stream().map(r -> {
            BigDecimal revenue = zeroIfNull(r.getRevenue());
            return new BrandBreakdown(
                    r.getBrandId(),
                    r.getBrandCode(),
                    r.getBrandName(),
                    r.getDocumentCount(),
                    zeroIfNull(r.getQuantitySold()),
                    revenue,
                    sharePercent(revenue, total));
        }).toList();
    }

    private static List<TopProductItem> mapTopProducts(List<TopProductRevenueProjection> rows, BigDecimal total) {
        return rows.stream().map(r -> {
            BigDecimal revenue = zeroIfNull(r.getRevenue());
            return new TopProductItem(
                    r.getVariantId(),
                    r.getProductId(),
                    r.getSku(),
                    r.getProductName(),
                    r.getVariantName(),
                    r.getColor(),
                    r.getSize(),
                    r.getCategoryName(),
                    r.getBrandName(),
                    zeroIfNull(r.getQuantitySold()),
                    r.getDocumentCount(),
                    revenue,
                    sharePercent(revenue, total));
        }).toList();
    }

    private static String normalizeChannel(String channel) {
        if (channel == null || channel.isBlank()) {
            return null;
        }
        String normalized = channel.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ALL" -> null;
            case "COUNTER", "POS", "IN_STORE" -> "COUNTER";
            case "ONLINE" -> "ONLINE";
            case "DIRECT_SALES" -> "DIRECT_SALES";
            default -> throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        };
    }

    private static String normalizeOrderType(String orderType) {
        if (orderType == null || orderType.isBlank()) {
            return null;
        }
        String normalized = orderType.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ALL" -> null;
            case "RETAIL", "PROJECT" -> normalized;
            default -> throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        };
    }

    private static int resolveTopLimit(Integer topLimit) {
        if (topLimit == null) {
            return DEFAULT_TOP_LIMIT;
        }
        if (topLimit < 1 || topLimit > MAX_TOP_LIMIT) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return topLimit;
    }

    private static BigDecimal sumDimensionRevenue(List<DimensionRevenueProjection> rows) {
        return rows.stream().map(r -> zeroIfNull(r.getRevenue())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal sharePercent(BigDecimal part, BigDecimal total) {
        if (total == null || total.signum() <= 0 || part == null || part.signum() <= 0) {
            return ZERO_TWO;
        }
        return part.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal growthPercent(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.signum() <= 0) {
            return null;
        }
        return current.subtract(previous).multiply(HUNDRED).divide(previous, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal average(BigDecimal total, long count) {
        if (count <= 0 || total == null) {
            return ZERO_TWO;
        }
        return total.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(VIETNAM_ZONE).toOffsetDateTime();
    }

    private record BucketRange(LocalDate key, LocalDate bucketStart, LocalDate bucketEnd, String label) {}
}
