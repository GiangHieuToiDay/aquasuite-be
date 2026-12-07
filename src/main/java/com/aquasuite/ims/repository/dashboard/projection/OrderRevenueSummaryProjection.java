package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;

/** Projection tổng hợp đơn hàng đã xác nhận trong kỳ báo cáo. */
public interface OrderRevenueSummaryProjection {
    long getOrderCount();

    BigDecimal getGrossSales();

    BigDecimal getDiscountAmount();

    BigDecimal getTotalRevenue();
}
