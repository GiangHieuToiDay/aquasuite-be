package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;

/** Projection tổng hợp hóa đơn đã phát hành (ISSUED) trong kỳ báo cáo. */
public interface InvoiceRevenueSummaryProjection {
    long getInvoiceCount();

    BigDecimal getSubtotal();

    BigDecimal getTaxAmount();

    BigDecimal getTotalRevenue();
}
