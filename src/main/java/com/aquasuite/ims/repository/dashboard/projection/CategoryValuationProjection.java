package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;
import java.util.UUID;

/** Projection định giá tồn kho phân nhóm theo danh mục sản phẩm. */
public interface CategoryValuationProjection {
    UUID getCategoryId();

    String getCategoryCode();

    String getCategoryName();

    long getSkuCount();

    BigDecimal getOnHandQty();

    BigDecimal getOnHandCostValue();

    BigDecimal getRetailValue();
}
