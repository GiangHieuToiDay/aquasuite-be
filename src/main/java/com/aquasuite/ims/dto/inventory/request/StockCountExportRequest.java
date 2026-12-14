package com.aquasuite.ims.dto.inventory.request;

import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.enums.inventory.StockCountExportScope;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record StockCountExportRequest(
        StockCountExportScope scope,
        @Pattern(regexp = "[A-Za-z0-9_-]{1,50}") String warehouseCode,
        @Size(max = 255) String keyword,
        InventoryStockStatus status,
        Boolean lowStockOnly,
        UUID stockCountId,
        Boolean blindCount
) {
    public StockCountExportRequest {
        lowStockOnly = Boolean.TRUE.equals(lowStockOnly);
        blindCount = Boolean.TRUE.equals(blindCount);
    }
}
