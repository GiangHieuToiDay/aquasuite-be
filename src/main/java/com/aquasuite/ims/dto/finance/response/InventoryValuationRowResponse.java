package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
public record InventoryValuationRowResponse(
        UUID variantId,
        String sku,
        UUID productId,
        String productCode,
        String productName,
        String variantName,
        String unit,
        UUID categoryId,
        String categoryName,
        UUID brandId,
        String brandName,
        String warehouseCode,
        BigDecimal onHandQty,
        BigDecimal reservedQty,
        BigDecimal availableQty,
        BigDecimal unitCost,
        BigDecimal totalStockValue,
        BigDecimal valueSharePercent
) {}
