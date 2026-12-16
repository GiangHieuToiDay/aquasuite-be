package com.aquasuite.ims.enums.dashboard;

/** Cơ sở xác định đơn giá vốn trong báo cáo định giá tồn kho. */
public enum InventoryCostBasis {
    /** Lấy giá vốn khai báo trên danh mục sản phẩm (product_variants.cost_price). */
    CATALOG_COST,
    /** Lấy đơn giá nhập bình quân gia quyền từ các phiếu nhập kho đã xác nhận (GRN CONFIRMED), fallback về CATALOG_COST. */
    WEIGHTED_RECEIPT_COST
}
