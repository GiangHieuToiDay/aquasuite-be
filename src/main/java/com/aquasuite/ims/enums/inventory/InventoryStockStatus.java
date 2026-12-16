package com.aquasuite.ims.enums.inventory;

/**
 * Trạng thái tồn kho hiển thị cho màn tra cứu (UC-31).
 * Suy ra từ tồn khả dụng và ngưỡng tối thiểu của SKU:
 *   - {@link #OUT_OF_STOCK}: tồn khả dụng ≤ 0.
 *   - {@link #LOW_STOCK}: có cài ngưỡng ({@code minimumQty > 0}) và tồn khả dụng ≤ ngưỡng nhưng vẫn > 0.
 *   - {@link #IN_STOCK}: các trường hợp còn lại (còn hàng và chưa chạm ngưỡng).
 */
public enum InventoryStockStatus {
    IN_STOCK,
    LOW_STOCK,
    OUT_OF_STOCK
}
