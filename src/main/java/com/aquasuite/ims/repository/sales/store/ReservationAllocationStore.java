package com.aquasuite.ims.repository.sales.store;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores allocation jobs in the same transaction as the verified payment. */
@Repository
@RequiredArgsConstructor
public class ReservationAllocationStore {
    private final ReservationJpaRepository reservations;

    public void enqueue(UUID id, UUID order) {
        reservations.enqueue(id, order);
    }

    public Optional<Job> find(UUID id) {
        return reservations.findAllocation(id).map(ReservationAllocationStore::job);
    }

    public Optional<Job> lock(UUID id) {
        return reservations.lockAllocation(id).map(ReservationAllocationStore::job);
    }

    public void done(UUID id) {
        reservations.completeAllocation(id);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failed(UUID id, String errorCode) {
        reservations.failAllocation(id, errorCode);
    }

    public List<UUID> due() {
        return reservations.dueAllocations();
    }

    private static Job job(ReservationJpaRepository.AllocationRow row) {
        return new Job(row.getId(), row.getOrderId(), row.getStatus());
    }

    public record Job(UUID id, UUID orderId, String status) {}
}
