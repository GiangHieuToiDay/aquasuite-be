package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Component
@RequiredArgsConstructor
public class PoCodeGenerator {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private static final DateTimeFormatter MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyyMM");
    private Clock purchasingClock = Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Autowired(required = false)
    public void setPurchasingClock(@Qualifier("purchasingClock") Clock purchasingClock) {
        if (purchasingClock != null) {
            this.purchasingClock = purchasingClock;
        }
    }

    /**
     * Tạo mã đơn mua hàng duy nhất theo định dạng PO-yyyyMM-xxxx (ví dụ: PO-202611-0001).
     */
    public synchronized String generatePoCode() {
        String monthPart = LocalDate.now(purchasingClock).format(MONTH_FORMATTER);
        String prefix = "PO-" + monthPart + "-";

        long currentCount = purchaseOrderRepository.countByPoCodeStartingWith(prefix);
        long nextSequence = currentCount + 1;

        String code = String.format("%s%04d", prefix, nextSequence);
        while (purchaseOrderRepository.existsByPoCode(code)) {
            nextSequence++;
            code = String.format("%s%04d", prefix, nextSequence);
        }

        return code;
    }
}