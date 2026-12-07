package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.util.UUID;

/** Projection thông tin một SKU đang hết hàng hoặc tồn khả dụng thấp hơn ngưỡng. */
public interface LowStockItemProjection {
    UUID getVariantId();

    String getSku();

    String getProductName();

    String getVariantName();

    String getWarehouseCode();

    BigDecimal getAvailableQty();

    BigDecimal getMinimumQty();
}
