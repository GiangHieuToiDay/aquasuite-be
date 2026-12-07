package com.aquasuite.ims.dto.dashboard.response;

import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Dữ liệu báo cáo định giá tồn kho (FE-11): tổng giá trị vốn, giá trị bán lẻ ước tính,
 * phân bổ theo kho/danh mục/thương hiệu, cảnh báo thiếu giá vốn/tồn chậm luân chuyển và bảng chi tiết SKU.
 */
public record InventoryValuationReportResponse(
        OffsetDateTime generatedAt,
        Filters filters,
        Summary summary,
        List<WarehouseValuation> byWarehouse,
        List<CategoryValuation> byCategory,
        List<BrandValuation> byBrand,
        ItemPage items) {

    public record Filters(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            InventoryStockStatus stockStatus,
            InventoryCostBasis costBasis,
            int slowMovingDays,
            boolean onlyInStock,
            String keyword,
            String sortBy,
            String direction) {}

    public record Summary(
            long totalSkuCount,
            long inStockSkuCount,
            long lowStockSkuCount,
            long outOfStockSkuCount,
            BigDecimal totalOnHandQty,
            BigDecimal totalReservedQty,
            BigDecimal totalAvailableQty,
            BigDecimal totalOnHandCostValue,
            BigDecimal totalReservedCostValue,
            BigDecimal totalAvailableCostValue,
            BigDecimal totalRetailValue,
            BigDecimal potentialGrossProfit,
            BigDecimal potentialGrossMarginPercent,
            long unvaluedSkuCount,
            long missingSellingPriceSkuCount,
            BigDecimal inactiveVariantCostValue,
            long slowMovingSkuCount,
            BigDecimal slowMovingCostValue) {}

    public record WarehouseValuation(
            String warehouseCode,
            long skuCount,
            BigDecimal onHandQty,
            BigDecimal onHandCostValue,
            BigDecimal retailValue,
            BigDecimal sharePercent) {}

    public record CategoryValuation(
            UUID categoryId,
            String categoryCode,
            String categoryName,
            long skuCount,
            BigDecimal onHandQty,
            BigDecimal onHandCostValue,
            BigDecimal retailValue,
            BigDecimal sharePercent) {}

    public record BrandValuation(
            UUID brandId,
            String brandCode,
            String brandName,
            long skuCount,
            BigDecimal onHandQty,
            BigDecimal onHandCostValue,
            BigDecimal retailValue,
            BigDecimal sharePercent) {}

    public record ValuationItem(
            UUID inventoryId,
            UUID variantId,
            UUID productId,
            String sku,
            String productName,
            String variantName,
            String color,
            String size,
            String unit,
            String categoryName,
            String brandName,
            String warehouseCode,
            String variantStatus,
            String stockStatus,
            BigDecimal onHandQty,
            BigDecimal reservedQty,
            BigDecimal availableQty,
            BigDecimal minimumQty,
            BigDecimal unitCost,
            BigDecimal sellingPrice,
            BigDecimal onHandCostValue,
            BigDecimal reservedCostValue,
            BigDecimal availableCostValue,
            BigDecimal retailValue,
            BigDecimal potentialGrossProfit,
            Instant lastOutboundAt,
            int daysSinceLastOutbound,
            boolean slowMoving) {}

    public record ItemPage(
            List<ValuationItem> content,
            int page,
            int size,
            long totalElements,
            int totalPages) {}
}
