package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;

/** Projection doanh thu phân nhóm theo kênh bán hoặc loại đơn hàng. */
public interface DimensionRevenueProjection {
    String getDimensionKey();

    long getDocumentCount();

    BigDecimal getRevenue();
}
