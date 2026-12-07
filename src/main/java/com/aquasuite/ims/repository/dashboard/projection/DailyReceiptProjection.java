package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Projection tổng tiền thực thu đã xác minh theo từng ngày (theo giờ Việt Nam). */
public interface DailyReceiptProjection {
    LocalDate getDate();

    BigDecimal getCollected();
}
