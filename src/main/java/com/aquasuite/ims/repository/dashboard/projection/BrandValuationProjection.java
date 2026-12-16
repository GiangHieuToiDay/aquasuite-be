package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.util.UUID;

/** Projection định giá tồn kho phân nhóm theo thương hiệu (hỗ trợ brandId null cho nhóm chưa gắn thương hiệu). */
public interface BrandValuationProjection {
    UUID getBrandId();

    String getBrandCode();

    String getBrandName();

    long getSkuCount();

    BigDecimal getOnHandQty();

    BigDecimal getOnHandCostValue();

    BigDecimal getRetailValue();
}
