package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Builder
public record SupplierContractUsageResponse(
        UUID supplierContractId,
        String contractCode,
        ContractCommitmentType commitmentType,
        SupplierContractEffectiveStatus effectiveStatus,
        BigDecimal maxTotalAmount,
        BigDecimal contractValue,
        BigDecimal consumedAmount,
        BigDecimal remainingAmount,
        BigDecimal valueProgressPercent,
        List<SkuUsageRow> skuProgress,
        List<ContractPoRow> purchaseOrders
) {
    @Builder
    public record SkuUsageRow(
            UUID supplierContractItemId,
            UUID variantId,
            String internalSku,
            String internalProductName,
            String internalUnit,
            BigDecimal convertedPreVatUnitCost,
            BigDecimal contractQty,
            BigDecimal consumedQty,
            BigDecimal remainingQty,
            BigDecimal progressPercent
    ) {
    }

    @Builder
    public record ContractPoRow(
            UUID purchaseOrderId,
            String poCode,
            PurchaseOrderStatus status,
            BigDecimal countedAmount
    ) {
    }
}
