package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;

/** Projection trả về cặp số lượng và tổng tiền từ truy vấn tổng hợp dashboard. */
public interface CountAmountProjection {
    long getCount();

    BigDecimal getAmount();
}
