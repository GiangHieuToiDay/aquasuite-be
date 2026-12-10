package com.aquasuite.ims.service.sales.helper;
import com.aquasuite.ims.service.sales.OrderReservationService;

import com.aquasuite.ims.repository.sales.ReservationRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReservationAllocationProcessor {
    private final ReservationRepository jobs;
    private final OrderRepository orders;
    private final OrderReservationService reservations;

    /**
     * Khóa tác vụ, chạy kiểm tra cọc và phân bổ, rồi đánh dấu đã xử lý.
     *
     * @param id mã tác vụ phân bổ
     */
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void process(UUID id) {
        var first = jobs.findAllocation(id);
        if (first.isEmpty() || "DONE".equals(first.get().getStatus())) return;
        orders.findByIdForUpdate(first.get().getOrderId());
        var job = jobs.lockAllocation(id);
        if (job.isEmpty() || "DONE".equals(job.get().getStatus())) return;
        reservations.allocateAutomatically(job.get().getOrderId(), id);
        jobs.completeAllocation(id);
    }
}
