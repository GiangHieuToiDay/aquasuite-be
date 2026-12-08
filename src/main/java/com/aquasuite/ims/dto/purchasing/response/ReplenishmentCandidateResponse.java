package com.aquasuite.ims.dto.purchasing.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Ứng viên lọc hàng loạt trên màn Tồn kho để tạo RFQ.
 * TUYỆT ĐỐI không chứa đơn giá nhập / giá vốn.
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
        int openRfqCount,
        BigDecimal pendingRfqQty,
        String rfqState,
        BigDecimal suggestedQty,
        boolean linkedToSupplier,
        boolean hasContract,
        BigDecimal contractRemainingQty
) {
}
