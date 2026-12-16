package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.util.UUID;

/** Projection doanh thu phân nhóm theo thương hiệu (hỗ trợ brandId null cho sản phẩm chưa gắn thương hiệu). */
public interface BrandRevenueProjection {
    UUID getBrandId();

    String getBrandCode();

    String getBrandName();

    long getDocumentCount();

    BigDecimal getQuantitySold();

    BigDecimal getRevenue();
}
