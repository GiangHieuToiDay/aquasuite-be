package com.aquasuite.ims.repository.sales.store;

import com.aquasuite.ims.repository.sales.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class OrderStockReservationStore {
    private final ReservationJpaRepository reservations;
    private final OrderRepository orders;

    public boolean requiresReservationReview(UUID order) {
        return reservations.requiresReview(order);
    }

    public void lockOrder(UUID order) {
        orders.findByIdForUpdate(order);
    }

    public void lockRequest(UUID request) {
        reservations.lockRequest("uc29:" + request);
    }

    public Optional<Selection> selection(UUID order) {
        return reservations.selection(order).map(row ->
                new Selection(row.getLines(), row.getPricing(), row.getValue(), row.getWarehouseCode(), row.getActorId()));
    }

    public void select(UUID order, String selection, String pricing, BigDecimal value, UUID actor) {
        reservations.insertSelection(order, selection, pricing, value, actor);
    }

    public void updateSelection(UUID order, String selection, String pricing, BigDecimal value, UUID actor) {
        reservations.updateSelection(order, selection, pricing, value, actor);
    }

    public void warehouse(UUID order, String warehouse) {
        reservations.setWarehouse(order, warehouse);
    }

    public Optional<String> operation(UUID request) {
        return reservations.operation(request);
    }

    public void record(UUID request, UUID order, String payload, UUID actor) {
        reservations.recordOperation(request, order, payload, actor);
    }

    public Optional<Allocation> latestAllocation(UUID order) {
        return reservations.latestAllocation(order).map(row ->
                new Allocation(row.getId(), row.getStatus(), row.getErrorCode()));
    }

    public void clearFailures(UUID order) {
        reservations.clearFailures(order);
    }

    public record Allocation(UUID allocationId, String status, String errorCode) {}
    public record Selection(String lines, String pricing, BigDecimal value, String warehouseCode, UUID actorId) {}
}
