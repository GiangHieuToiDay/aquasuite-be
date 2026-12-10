package com.aquasuite.ims.service.sales.helper;

import com.aquasuite.ims.repository.sales.ReservationRepository;
import com.aquasuite.ims.exception.AppException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReservationAllocationRunner {
    private static final int RETRY_DELAY_SECONDS = 30;

    private final ReservationAllocationProcessor processor;
    private final ReservationRepository jobs;

    /**
     * Chạy tác vụ phân bổ và ghi mã lỗi khi lần xử lý thất bại.
     *
     * @param id mã tác vụ phân bổ
     */
    public void attempt(UUID id) {
        try {
            processor.process(id);
        } catch (RuntimeException failure) {
            String code = failure instanceof AppException business
                    ? business.getErrorCode().getCode() : "SALES_DEPOSIT_006";
            log.warn("Deposit allocation {} failed with {}",id,code);
            try { jobs.failAllocation(id, code, RETRY_DELAY_SECONDS); }
            catch (RuntimeException unavailable) {
                // The original durable PENDING row remains eligible for restart/retry recovery.
                log.warn("Could not record allocation failure for {}",id);
            }
        }
    }
}
