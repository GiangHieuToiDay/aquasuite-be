package com.aquasuite.ims.dto.purchasing.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Builder
public record ApplyQuotationResultResponse(
        PurchaseOrderResponse purchaseOrder,
        List<AppliedQuotationItemInfo> appliedItems,
        List<SkippedQuotationItemInfo> skippedItems
) {
    @Builder
    public record AppliedQuotationItemInfo(
            UUID variantId,
            String sku,
            UUID sourceQuotationItemId,
            BigDecimal resolvedUnitCost,
            BigDecimal appliedMinQty
    ) {
    }

    @Builder
    public record SkippedQuotationItemInfo(
            UUID variantId,
            String sku,
            String reason
    ) {
    }
}
