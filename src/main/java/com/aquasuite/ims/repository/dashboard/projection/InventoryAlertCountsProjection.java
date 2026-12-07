package com.aquasuite.ims.repository.dashboard.projection;

/** Projection số lượng SKU tồn thấp và hết hàng hiện tại. */
public interface InventoryAlertCountsProjection {
    long getLowStockCount();

    long getOutOfStockCount();
}
