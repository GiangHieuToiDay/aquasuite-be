package com.aquasuite.ims.repository.fulfillment.store;

import com.aquasuite.ims.service.finance.CodService.Commitment;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DeliveryIssueStore {
    private final DeliveryIssueJpaRepository deliveries;

    public void lockRequest(UUID id) {
        deliveries.lockRequest("delivery-create:" + id);
    }

    public UUID orderId(UUID id) {
        return deliveries.orderId(id).orElse(null);
    }

    public int nextBatch(UUID order) {
        return deliveries.nextBatch(order);
    }

    public boolean hasAmbiguousLegacy(UUID order) {
        return deliveries.hasAmbiguousLegacy(order);
    }

    public Map<UUID, BigDecimal> issued(UUID order) {
        return quantities(deliveries.issued(order));
    }

    public Map<UUID, BigDecimal> issuedForInvoice(UUID invoice) {
        return quantities(deliveries.issuedForInvoice(invoice));
    }

    public List<Commitment> commitments(UUID order) {
        return deliveries.commitments(order).stream()
                .map(row -> new Commitment(row.getDeliveryId(), row.getAmount())).toList();
    }

    private static Map<UUID, BigDecimal> quantities(List<DeliveryIssueJpaRepository.IssuedQuantity> rows) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        for (var row : rows) {
            result.put(row.getOrderItemId(), row.getQuantity());
        }
        return result;
    }
}
