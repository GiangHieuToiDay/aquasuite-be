package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;

/** Projection tổng hợp KPI định giá tồn kho và các chỉ số cảnh báo chất lượng dữ liệu / tồn chậm. */
public interface InventoryValuationSummaryProjection {
    long getTotalSkuCount();

    long getInStockSkuCount();

    long getLowStockSkuCount();

    long getOutOfStockSkuCount();

    BigDecimal getTotalOnHandQty();

    BigDecimal getTotalReservedQty();

    BigDecimal getTotalAvailableQty();

    BigDecimal getTotalOnHandCostValue();

    BigDecimal getTotalReservedCostValue();

    BigDecimal getTotalAvailableCostValue();

    BigDecimal getTotalRetailValue();

    long getUnvaluedSkuCount();

    long getMissingSellingPriceSkuCount();

    BigDecimal getInactiveVariantCostValue();

    long getSlowMovingSkuCount();

    BigDecimal getSlowMovingCostValue();
}
