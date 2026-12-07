package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Projection số đơn và tổng giá trị đơn theo từng ngày (theo giờ Việt Nam). */
public interface DailyOrderProjection {
    LocalDate getDate();

    long getOrderCount();

    BigDecimal getOrderValue();
}
