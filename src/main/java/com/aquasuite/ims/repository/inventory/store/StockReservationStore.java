package com.aquasuite.ims.repository.inventory.store;

import com.aquasuite.ims.dto.inventory.response.SkuReservationStock;
import com.aquasuite.ims.service.inventory.StockReservationService.Activity;
import com.aquasuite.ims.service.inventory.StockReservationService.Reservation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class StockReservationStore {
    private final StockReservationJpaRepository reservations;

    public List<SkuReservationStock> stockByVariant(UUID variantId) {
        return reservations.stockByVariant(variantId).stream()
                .map(row -> new SkuReservationStock(row.getVariantId(), row.getWarehouseCode(),
                        row.getOnHandQty(), row.getReservedQty(), row.getAvailableQty()))
                .toList();
    }

    public List<UUID> lockInventories(UUID variantId) {
        return reservations.lockInventories(variantId);
    }

    public boolean reconciled(UUID variantId) {
        return reservations.reconciled(variantId);
    }

    /** A positive difference belongs to other workflows; never claim or free it here. */
    public boolean coversRecordedHolds(UUID variantId) {
        return reservations.coversRecordedHolds(variantId);
    }

    // Transaction-scoped locks serialize retry keys and source lines even before rows exist.
    public void lock(String key) {
        reservations.lock(key);
    }

    public List<String> operation(UUID id) {
        return reservations.operation(id).map(row -> List.of(row.getPayload(), row.getResultJson())).orElseGet(List::of);
    }

    public List<Reservation> line(UUID order, UUID item) {
        return reservations.line(order, item).stream().map(StockReservationStore::reservation).toList();
    }

    public Reservation find(UUID id) {
        return reservations.reservation(id).map(StockReservationStore::reservation).orElse(null);
    }

    public List<Reservation> order(UUID id) {
        return reservations.order(id).stream().map(StockReservationStore::reservation).toList();
    }

    public void insert(Reservation r, UUID inventoryId) {
        reservations.insert(r.reservationId(), inventoryId, r.orderId(), r.orderItemId(), r.variantId(),
                r.warehouseCode(), r.requestedQty(), r.heldQty(), r.consumedQty(), r.releasedQty());
    }

    public void quantities(Reservation r) {
        reservations.quantities(r.reservationId(), r.heldQty(), r.releasedQty());
    }

    public void consume(UUID id, BigDecimal fromHold, BigDecimal issued) {
        reservations.consume(id, fromHold, issued);
    }

    public void updateRequestedQty(UUID orderId, UUID orderItemId, BigDecimal requestedQty) {
        reservations.updateRequestedQty(orderId, orderItemId, requestedQty);
    }

    public void record(UUID request, Reservation r, String action, String payload, String result,
                       BigDecimal before, UUID actor, String reason) {
        reservations.record(request, r.reservationId(), action, payload, result, before, r.heldQty(), actor, reason);
    }

    public List<Activity> history(UUID id) {
        return reservations.history(id).stream()
                .map(row -> new Activity(row.getRequestId(), id, row.getAction(), row.getHeldBefore(),
                        row.getHeldAfter(), row.getActorId(), row.getReason(), row.getCreatedAt()))
                .toList();
    }

    private static Reservation reservation(StockReservationJpaRepository.ReservationRow row) {
        return new Reservation(row.getReservationId(), row.getOrderId(), row.getOrderItemId(), row.getVariantId(),
                row.getWarehouseCode(), row.getRequestedQty(), row.getHeldQty(), row.getConsumedQty(),
                row.getReleasedQty(), row.getWaitingQty());
    }
}
