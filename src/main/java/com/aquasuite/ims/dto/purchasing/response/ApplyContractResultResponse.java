package com.aquasuite.ims.dto.purchasing.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Builder
public record ApplyContractResultResponse(
        PurchaseOrderResponse purchaseOrder,
        List<AppliedContractItemInfo> appliedItems,
        List<SkippedContractItemInfo> skippedItems,
        List<String> warnings
) {
    @Builder
    public record AppliedContractItemInfo(
            UUID variantId,
            String sku,
            UUID sourceContractItemId,
            BigDecimal resolvedUnitCost
    ) {
    }

    @Builder
    public record SkippedContractItemInfo(
            UUID variantId,
            String sku,
            String reason
    ) {
    }
}
