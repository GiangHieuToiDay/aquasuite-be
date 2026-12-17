package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse.ItemSupplierOption;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse.PrefillItem;
import com.aquasuite.ims.service.purchasing.helper.RestockPlanner;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class RestockPlannerTest {
    private final Map<UUID, BigDecimal> quantities = new HashMap<>();

    private PrefillItem item(UUID... suppliers) {
        UUID variant = UUID.randomUUID();
        quantities.put(variant, BigDecimal.TEN);
        return PrefillItem.builder().variantId(variant).supplierOptions(Arrays.stream(suppliers)
                .map(id -> ItemSupplierOption.builder().supplierId(id).lastSupplyPrice(BigDecimal.ONE).build())
                .toList()).build();
    }

    @Test
    void commonSupplierWinsAndProductLevelPriceIsNotCopied() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        var result = RestockPlanner.plan(List.of(item(a, b), item(b, c), item()), quantities, List.of());
        assertEquals(1, result.groups().size());
        assertEquals(b, result.groups().getFirst().supplierId());
        assertEquals(2, result.groups().getFirst().items().size());
        assertNull(result.groups().getFirst().items().getFirst().sku().getLastSupplyPrice());
        assertEquals(BigDecimal.TEN, result.unassignedItems().getFirst().quantity());
    }

    @Test
    void supplierPriceOnlyForAnUnambiguousVariant() {
        var line = item(UUID.randomUUID());
        line.setSingleVariant(true);
        RestockPlanner.plan(List.of(line), quantities, List.of());
        assertEquals(BigDecimal.ONE, line.getLastSupplyPrice());
        assertEquals("SUPPLIER", line.getSupplierOptions().getFirst().getPriceSource());
    }

    @Test
    void keepsSeparateSuppliersAndReusesExistingGroup() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        var result = RestockPlanner.plan(List.of(item(a, c), item(b), item(a)), quantities, List.of());
        assertEquals(2, result.groups().size());
        assertEquals(2, result.groups().stream().filter(g -> g.supplierId().equals(a))
                .findFirst().orElseThrow().items().size());
        assertTrue(result.unassignedItems().isEmpty());
    }
}
