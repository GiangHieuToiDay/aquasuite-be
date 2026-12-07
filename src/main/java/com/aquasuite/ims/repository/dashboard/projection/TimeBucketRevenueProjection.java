package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Projection một điểm dữ liệu chuỗi thời gian (theo ngày/tuần/tháng giờ Việt Nam). */
public interface TimeBucketRevenueProjection {
    LocalDate getBucketDate();

    long getDocumentCount();

    BigDecimal getAmount();
}
