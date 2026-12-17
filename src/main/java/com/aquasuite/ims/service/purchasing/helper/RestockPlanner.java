package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse.ItemSupplierOption;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse.PrefillItem;
import com.aquasuite.ims.dto.purchasing.response.RestockPreview;
import com.aquasuite.ims.dto.purchasing.response.RestockPreview.Group;
import com.aquasuite.ims.dto.purchasing.response.RestockPreview.Line;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository.LastPurchase;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

public final class RestockPlanner {
    private RestockPlanner() {}

    public static RestockPreview plan(List<PrefillItem> items, Map<UUID, BigDecimal> quantities,
                                      List<LastPurchase> history) {
        Map<UUID, Map<UUID, LastPurchase>> purchases = new HashMap<>();
        for (var purchase : history) {
            purchases.computeIfAbsent(purchase.getVariantId(), id -> new HashMap<>())
                    .put(purchase.getSupplierId(), purchase);
        }
        Map<UUID, Integer> remaining = new HashMap<>();
        for (var item : items) {
            for (var option : item.getSupplierOptions()) {
                remaining.merge(option.getSupplierId(), 1, Integer::sum);
            }
        }
        Map<UUID, Group> groups = new LinkedHashMap<>();
        List<Line> unassigned = new ArrayList<>();
        var ordered = items.stream().sorted(Comparator
                .comparingInt((PrefillItem i) -> i.getSupplierOptions().size())
                .thenComparing(PrefillItem::getVariantId)).toList();
        for (var item : ordered) {
            var line = new Line(item, quantities.get(item.getVariantId()));
            var options = item.getSupplierOptions();
            if (options.isEmpty()) {
                unassigned.add(line);
                continue;
            }
            var prices = purchases.getOrDefault(item.getVariantId(), Map.of());
            for (var option : options) {
                var purchase = prices.get(option.getSupplierId());
                if (purchase != null && purchase.getUnitCost() != null) {
                    option.setLastSupplyPrice(purchase.getUnitCost());
                    option.setPriceSource("PURCHASE_ORDER");
                } else if (item.isSingleVariant() && option.getLastSupplyPrice() != null) {
                    option.setPriceSource("SUPPLIER");
                } else {
                    option.setLastSupplyPrice(null);
                }
            }
            var selected = options.stream().min(Comparator
                    .comparing((ItemSupplierOption o) -> !groups.containsKey(o.getSupplierId()))
                    .thenComparingInt(o -> -remaining.get(o.getSupplierId()))
                    .thenComparing(o -> Optional.ofNullable(prices.get(o.getSupplierId()))
                            .map(LastPurchase::getConfirmedAt).orElse(OffsetDateTime.MIN), Comparator.reverseOrder())
                    .thenComparing(ItemSupplierOption::getSupplierCode, Comparator.nullsLast(String::compareTo))
                    .thenComparing(ItemSupplierOption::getSupplierId)).orElseThrow();
            item.setLastSupplyPrice(selected.getLastSupplyPrice());
            groups.computeIfAbsent(selected.getSupplierId(), id ->
                    new Group(id, selected.getSupplierName(), new ArrayList<>())).items().add(line);
            options.forEach(o -> remaining.merge(o.getSupplierId(), -1, Integer::sum));
        }
        return new RestockPreview(List.copyOf(groups.values()), unassigned);
    }
}
