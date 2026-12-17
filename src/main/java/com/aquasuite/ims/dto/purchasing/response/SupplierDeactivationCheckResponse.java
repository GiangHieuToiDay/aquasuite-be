package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import lombok.Builder;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
public record SupplierDeactivationCheckResponse(
        UUID supplierId,
        String supplierCode,
        String supplierName,
        boolean canDeactivate,
        boolean requiresDraftConfirmation,
        String blockedReason,
        List<PoBrief> activePos,
        List<PoBrief> draftPos
) {
    @Builder
    public record PoBrief(
            UUID purchaseOrderId,
            String poCode,
            PurchaseOrderStatus status,
            LocalDate orderDate
    ) {}
}
