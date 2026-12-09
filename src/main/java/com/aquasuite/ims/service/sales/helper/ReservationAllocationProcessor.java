package com.aquasuite.ims.service.sales.helper;
import com.aquasuite.ims.service.sales.OrderReservationService;

import com.aquasuite.ims.repository.sales.store.OrderStockReservationStore;
import com.aquasuite.ims.repository.sales.store.ReservationAllocationStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReservationAllocationProcessor {
    private final ReservationAllocationStore jobs;
    private final OrderStockReservationStore selections;
    private final OrderReservationService reservations;

    /**
     * Khóa tác vụ, chạy kiểm tra cọc và phân bổ, rồi đánh dấu đã xử lý.
     *
     * @param id mã tác vụ phân bổ
     */
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void process(UUID id) {
        var first = jobs.find(id);
        if (first.isEmpty() || "DONE".equals(first.get().status())) return;
        selections.lockOrder(first.get().orderId());
        var job = jobs.lock(id);
        if (job.isEmpty() || "DONE".equals(job.get().status())) return;
        reservations.allocateAutomatically(job.get().orderId(), id);
        jobs.done(id);
    }
}
