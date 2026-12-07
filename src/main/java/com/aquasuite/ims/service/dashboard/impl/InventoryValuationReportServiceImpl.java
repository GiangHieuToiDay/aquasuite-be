package com.aquasuite.ims.service.dashboard.impl;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.BrandValuation;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.CategoryValuation;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.Filters;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.ItemPage;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.Summary;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.ValuationItem;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.WarehouseValuation;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.repository.dashboard.InventoryValuationReportRepository;
import com.aquasuite.ims.repository.dashboard.projection.BrandValuationProjection;
import com.aquasuite.ims.repository.dashboard.projection.CategoryValuationProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryValuationItemProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryValuationSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.WarehouseValuationProjection;
import com.aquasuite.ims.service.dashboard.InventoryValuationReportService;
import com.aquasuite.ims.service.dashboard.export.InventoryValuationReportExporter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InventoryValuationReportServiceImpl implements InventoryValuationReportService {
    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int DEFAULT_SLOW_MOVING_DAYS = 90;
    static final int MAX_SLOW_MOVING_DAYS = 365;
    static final int DEFAULT_PAGE = 0;
    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 100;
    static final int EXCEL_EXPORT_MAX_ROWS = 5000;
    static final String DEFAULT_SORT_BY = "onHandCostValue";
    static final String DEFAULT_DIRECTION = "DESC";

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "onHandCostValue", "retailValue", "onHandQty", "daysSinceLastOutbound", "sku");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal ZERO_TWO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final InventoryValuationReportRepository repository;
    private final InventoryValuationReportExporter exporter;

    @Override
    @Transactional(readOnly = true)
    public ExportedReportFile exportInventoryValuationReport(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            InventoryStockStatus stockStatus,
            InventoryCostBasis costBasis,
            Integer slowMovingDays,
            Boolean onlyInStock,
            String keyword,
            String sortBy,
            String direction,
            ReportExportFormat format) {
        ReportExportFormat resolvedFormat = format != null ? format : ReportExportFormat.XLSX;
        int exportLimit = resolvedFormat == ReportExportFormat.PDF
                ? InventoryValuationReportExporter.PDF_TOP_SKU_LIMIT
                : EXCEL_EXPORT_MAX_ROWS;
        InventoryValuationReportResponse report = buildReport(
                warehouseCode, categoryId, brandId, stockStatus, costBasis,
                slowMovingDays, onlyInStock, keyword, sortBy, direction, 0, exportLimit);
        return exporter.export(report, resolvedFormat);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryValuationReportResponse getInventoryValuationReport(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            InventoryStockStatus stockStatus,
            InventoryCostBasis costBasis,
            Integer slowMovingDays,
            Boolean onlyInStock,
            String keyword,
            String sortBy,
            String direction,
            Integer page,
            Integer size) {
        return buildReport(
                warehouseCode, categoryId, brandId, stockStatus, costBasis,
                slowMovingDays, onlyInStock, keyword, sortBy, direction,
                resolvePage(page), resolveSize(size));
    }

    private InventoryValuationReportResponse buildReport(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            InventoryStockStatus stockStatus,
            InventoryCostBasis costBasis,
            Integer slowMovingDays,
            Boolean onlyInStock,
            String keyword,
            String sortBy,
            String direction,
            int resolvedPage,
            int resolvedSize) {

        String normalizedWarehouse = normalizeWarehouse(warehouseCode);
        InventoryCostBasis resolvedCostBasis = costBasis != null ? costBasis : InventoryCostBasis.CATALOG_COST;
        int resolvedSlowMovingDays = resolveSlowMovingDays(slowMovingDays);
        boolean resolvedOnlyInStock = onlyInStock != null
                ? onlyInStock
                : stockStatus != InventoryStockStatus.OUT_OF_STOCK;
        String normalizedKeyword = normalizeKeyword(keyword);
        String resolvedSortBy = resolveSortBy(sortBy);
        String resolvedDirection = resolveDirection(direction);
        String stockStatusName = stockStatus != null ? stockStatus.name() : null;

        Instant referenceTime = Instant.now();
        OffsetDateTime generatedAt = referenceTime.atZone(VIETNAM_ZONE).toOffsetDateTime();

        InventoryValuationSummaryProjection summaryRow = repository.getSummary(
                normalizedWarehouse, categoryId, brandId, stockStatusName,
                resolvedCostBasis.name(), resolvedSlowMovingDays, normalizedKeyword, referenceTime);

        Summary summary = mapSummary(summaryRow);
        BigDecimal totalCostBase = summary.totalOnHandCostValue();

        List<WarehouseValuation> byWarehouse = mapWarehouses(
                repository.getByWarehouse(
                        normalizedWarehouse, categoryId, brandId, stockStatusName,
                        resolvedCostBasis.name(), resolvedSlowMovingDays, normalizedKeyword, referenceTime),
                totalCostBase);

        List<CategoryValuation> byCategory = mapCategories(
                repository.getByCategory(
                        normalizedWarehouse, categoryId, brandId, stockStatusName,
                        resolvedCostBasis.name(), resolvedSlowMovingDays, normalizedKeyword, referenceTime),
                totalCostBase);

        List<BrandValuation> byBrand = mapBrands(
                repository.getByBrand(
                        normalizedWarehouse, categoryId, brandId, stockStatusName,
                        resolvedCostBasis.name(), resolvedSlowMovingDays, normalizedKeyword, referenceTime),
                totalCostBase);

        long totalElements = repository.countItems(
                normalizedWarehouse, categoryId, brandId, stockStatusName,
                resolvedCostBasis.name(), resolvedSlowMovingDays, resolvedOnlyInStock,
                normalizedKeyword, referenceTime);

        int offset = resolvedPage * resolvedSize;
        List<ValuationItem> content = totalElements == 0 || offset >= totalElements
                ? List.of()
                : mapItems(repository.getItems(
                        normalizedWarehouse, categoryId, brandId, stockStatusName,
                        resolvedCostBasis.name(), resolvedSlowMovingDays, resolvedOnlyInStock,
                        normalizedKeyword, referenceTime, resolvedSortBy, resolvedDirection,
                        resolvedSize, offset));

        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / resolvedSize);

        return new InventoryValuationReportResponse(
                generatedAt,
                new Filters(
                        normalizedWarehouse, categoryId, brandId, stockStatus, resolvedCostBasis,
                        resolvedSlowMovingDays, resolvedOnlyInStock, normalizedKeyword,
                        resolvedSortBy, resolvedDirection),
                summary,
                byWarehouse,
                byCategory,
                byBrand,
                new ItemPage(content, resolvedPage, resolvedSize, totalElements, totalPages));
    }

    private static Summary mapSummary(InventoryValuationSummaryProjection s) {
        if (s == null) {
            return new Summary(
                    0, 0, 0, 0,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, ZERO_TWO,
                    0, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO);
        }
        BigDecimal onHandCost = zeroIfNull(s.getTotalOnHandCostValue());
        BigDecimal retailValue = zeroIfNull(s.getTotalRetailValue());
        BigDecimal potentialGrossProfit = retailValue.subtract(onHandCost);
        BigDecimal marginPercent = retailValue.signum() > 0
                ? potentialGrossProfit.multiply(HUNDRED).divide(retailValue, 2, RoundingMode.HALF_UP)
                : ZERO_TWO;

        return new Summary(
                s.getTotalSkuCount(),
                s.getInStockSkuCount(),
                s.getLowStockSkuCount(),
                s.getOutOfStockSkuCount(),
                zeroIfNull(s.getTotalOnHandQty()),
                zeroIfNull(s.getTotalReservedQty()),
                zeroIfNull(s.getTotalAvailableQty()),
                onHandCost,
                zeroIfNull(s.getTotalReservedCostValue()),
                zeroIfNull(s.getTotalAvailableCostValue()),
                retailValue,
                potentialGrossProfit,
                marginPercent,
                s.getUnvaluedSkuCount(),
                s.getMissingSellingPriceSkuCount(),
                zeroIfNull(s.getInactiveVariantCostValue()),
                s.getSlowMovingSkuCount(),
                zeroIfNull(s.getSlowMovingCostValue()));
    }

    private static List<WarehouseValuation> mapWarehouses(
            List<WarehouseValuationProjection> rows, BigDecimal totalCost) {
        return rows.stream().map(r -> {
            BigDecimal cost = zeroIfNull(r.getOnHandCostValue());
            return new WarehouseValuation(
                    r.getWarehouseCode(),
                    r.getSkuCount(),
                    zeroIfNull(r.getOnHandQty()),
                    cost,
                    zeroIfNull(r.getRetailValue()),
                    sharePercent(cost, totalCost));
        }).toList();
    }

    private static List<CategoryValuation> mapCategories(
            List<CategoryValuationProjection> rows, BigDecimal totalCost) {
        return rows.stream().map(r -> {
            BigDecimal cost = zeroIfNull(r.getOnHandCostValue());
            return new CategoryValuation(
                    r.getCategoryId(),
                    r.getCategoryCode(),
                    r.getCategoryName(),
                    r.getSkuCount(),
                    zeroIfNull(r.getOnHandQty()),
                    cost,
                    zeroIfNull(r.getRetailValue()),
                    sharePercent(cost, totalCost));
        }).toList();
    }

    private static List<BrandValuation> mapBrands(
            List<BrandValuationProjection> rows, BigDecimal totalCost) {
        return rows.stream().map(r -> {
            BigDecimal cost = zeroIfNull(r.getOnHandCostValue());
            return new BrandValuation(
                    r.getBrandId(),
                    r.getBrandCode(),
                    r.getBrandName(),
                    r.getSkuCount(),
                    zeroIfNull(r.getOnHandQty()),
                    cost,
                    zeroIfNull(r.getRetailValue()),
                    sharePercent(cost, totalCost));
        }).toList();
    }

    private static List<ValuationItem> mapItems(List<InventoryValuationItemProjection> rows) {
        return rows.stream().map(r -> {
            BigDecimal onHandCost = zeroIfNull(r.getOnHandCostValue());
            BigDecimal retail = zeroIfNull(r.getRetailValue());
            return new ValuationItem(
                    r.getInventoryId(),
                    r.getVariantId(),
                    r.getProductId(),
                    r.getSku(),
                    r.getProductName(),
                    r.getVariantName(),
                    r.getColor(),
                    r.getSize(),
                    r.getUnit(),
                    r.getCategoryName(),
                    r.getBrandName(),
                    r.getWarehouseCode(),
                    r.getVariantStatus(),
                    r.getStockStatus(),
                    zeroIfNull(r.getOnHandQty()),
                    zeroIfNull(r.getReservedQty()),
                    zeroIfNull(r.getAvailableQty()),
                    zeroIfNull(r.getMinimumQty()),
                    zeroIfNull(r.getUnitCost()),
                    r.getSellingPrice(),
                    onHandCost,
                    zeroIfNull(r.getReservedCostValue()),
                    zeroIfNull(r.getAvailableCostValue()),
                    retail,
                    retail.subtract(onHandCost),
                    r.getLastOutboundAt(),
                    r.getDaysSinceLastOutbound(),
                    r.getSlowMoving());
        }).toList();
    }

    private static String normalizeWarehouse(String warehouseCode) {
        if (warehouseCode == null || warehouseCode.isBlank()) {
            return null;
        }
        String trimmed = warehouseCode.trim().toUpperCase(Locale.ROOT);
        if (trimmed.length() > 50) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return trimmed;
    }

    private static String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String trimmed = keyword.trim();
        if (trimmed.length() > 100) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return trimmed;
    }

    private static int resolveSlowMovingDays(Integer slowMovingDays) {
        if (slowMovingDays == null) {
            return DEFAULT_SLOW_MOVING_DAYS;
        }
        if (slowMovingDays < 1 || slowMovingDays > MAX_SLOW_MOVING_DAYS) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return slowMovingDays;
    }

    private static String resolveSortBy(String sortBy) {
        if (sortBy == null || sortBy.isBlank()) {
            return DEFAULT_SORT_BY;
        }
        String trimmed = sortBy.trim();
        if (!ALLOWED_SORT_FIELDS.contains(trimmed)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return trimmed;
    }

    private static String resolveDirection(String direction) {
        if (direction == null || direction.isBlank()) {
            return DEFAULT_DIRECTION;
        }
        String upper = direction.trim().toUpperCase(Locale.ROOT);
        if (!"ASC".equals(upper) && !"DESC".equals(upper)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return upper;
    }

    private static int resolvePage(Integer page) {
        if (page == null) {
            return DEFAULT_PAGE;
        }
        if (page < 0) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return page;
    }

    private static int resolveSize(Integer size) {
        if (size == null) {
            return DEFAULT_SIZE;
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        return size;
    }

    private static BigDecimal sharePercent(BigDecimal part, BigDecimal total) {
        if (total == null || total.signum() <= 0 || part == null || part.signum() <= 0) {
            return ZERO_TWO;
        }
        return part.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
