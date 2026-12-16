package com.aquasuite.ims.dto.purchasing.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Ứng viên lọc hàng loạt trên màn Tồn kho để tạo PO hoặc copy tin nhắn hỏi giá NCC.
 */
@Builder
public record ReplenishmentCandidateResponse(
        UUID variantId,
        UUID productId,
        String sku,
        String variantName,
        String productName,
        UUID categoryId,
        String categoryName,
        String unit,
        BigDecimal onHandQty,
        BigDecimal reservedQty,
        BigDecimal availableQty,
        BigDecimal minimumQty,
        BigDecimal maximumQty,
        BigDecimal incomingQty,
        BigDecimal suggestedQty,
        boolean linkedToSupplier,
        boolean coveredByIncoming
) {
}
