package com.aquasuite.ims.dto.purchasing.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
public record SupplierVariantMappingResponse(
        UUID mappingId,
        UUID supplierId,
        UUID variantId,
        String internalSku,
        String internalProductName,
        String internalUnit,
        String supplierItemCode,
        String supplierItemName,
        String supplierUom,
        BigDecimal conversionFactor,
        OffsetDateTime updatedAt
) {
}
