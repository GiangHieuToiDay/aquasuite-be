package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
public record InventoryValuationReportResponse(
        LocalDate asOfDate,
        String warehouseCode,
        UUID categoryId,
        UUID brandId,
        String keyword,
        long totalSkuRows,
        BigDecimal totalOnHandQty,
        BigDecimal totalReservedQty,
        BigDecimal totalAvailableQty,
        BigDecimal totalInventoryValue,
        List<InventoryValuationRowResponse> rows
) {}
