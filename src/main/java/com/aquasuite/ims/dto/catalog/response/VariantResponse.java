package com.aquasuite.ims.dto.catalog.response;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public record VariantResponse(UUID id, UUID productId, String sku, String variantName, String unit,
                              BigDecimal conversionRate, String color, String size, BigDecimal weight,
                              Map<String, Object> technicalSpec, BigDecimal costPrice, BigDecimal sellingPrice,
                              UUID warrantyPolicyId, boolean serialTracking, String status,
                              String warehouseCode,
                              BigDecimal onHandQty,
                              BigDecimal reservedQty,
                              BigDecimal availableQty,
                              BigDecimal minimumQty,
                              boolean lowStock,
                              /* Đơn giá lần nhập kho gần nhất; null nếu chưa nhập hoặc không có quyền xem giá vốn. */
                              BigDecimal lastReceiptCost) {
}
