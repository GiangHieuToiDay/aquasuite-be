package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.util.UUID;

/** Projection doanh thu phân nhóm theo danh mục sản phẩm. */
public interface CategoryRevenueProjection {
    UUID getCategoryId();

    String getCategoryCode();

    String getCategoryName();

    long getDocumentCount();

    BigDecimal getQuantitySold();

    BigDecimal getRevenue();
}
