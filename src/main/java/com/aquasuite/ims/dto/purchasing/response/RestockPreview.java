package com.aquasuite.ims.dto.purchasing.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RestockPreview(List<Group> groups, List<Line> unassignedItems) {
    public record Group(UUID supplierId, String supplierName, List<Line> items) {}
    public record Line(PurchaseOrderRestockPrefillResponse.PrefillItem sku, BigDecimal quantity) {}
}
