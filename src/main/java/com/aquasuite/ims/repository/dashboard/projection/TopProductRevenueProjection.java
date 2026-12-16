package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.util.UUID;

/** Projection doanh thu theo từng SKU biến thể (kèm màu sắc, kích thước, danh mục, thương hiệu). */
public interface TopProductRevenueProjection {
    UUID getVariantId();

    UUID getProductId();

    String getSku();

    String getProductName();

    String getVariantName();

    String getColor();

    String getSize();

    String getCategoryName();

    String getBrandName();

    BigDecimal getQuantitySold();

    long getDocumentCount();

    BigDecimal getRevenue();
}
