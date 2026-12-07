package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Projection một dòng chi tiết định giá tồn kho theo cặp (variant, warehouse). */
public interface InventoryValuationItemProjection {
    UUID getInventoryId();

    UUID getVariantId();

    UUID getProductId();

    String getSku();

    String getProductName();

    String getVariantName();

    String getColor();

    String getSize();

    String getUnit();

    String getCategoryName();

    String getBrandName();

    String getWarehouseCode();

    String getVariantStatus();

    String getStockStatus();

    BigDecimal getOnHandQty();

    BigDecimal getReservedQty();

    BigDecimal getAvailableQty();

    BigDecimal getMinimumQty();

    BigDecimal getUnitCost();

    BigDecimal getSellingPrice();

    BigDecimal getOnHandCostValue();

    BigDecimal getReservedCostValue();

    BigDecimal getAvailableCostValue();

    BigDecimal getRetailValue();

    Instant getLastOutboundAt();

    int getDaysSinceLastOutbound();

    boolean getSlowMoving();
}
