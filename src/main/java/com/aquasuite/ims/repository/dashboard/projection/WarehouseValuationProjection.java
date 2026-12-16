package com.aquasuite.ims.repository.dashboard.projection;

import java.math.BigDecimal;

/** Projection định giá tồn kho phân nhóm theo kho. */
public interface WarehouseValuationProjection {
    String getWarehouseCode();

    long getSkuCount();

    BigDecimal getOnHandQty();

    BigDecimal getOnHandCostValue();

    BigDecimal getRetailValue();
}
