package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Component
@RequiredArgsConstructor
public class PoCodeGenerator {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private static final DateTimeFormatter MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyyMM");

    /**
     * Tạo mã đơn mua hàng duy nhất theo định dạng PO-yyyyMM-xxxx (ví dụ: PO-202611-0001).
     */
    public String generatePoCode() {
        String monthPart = LocalDate.now().format(MONTH_FORMATTER);
        String prefix = "PO-" + monthPart + "-";

        // Serialize monthly numbering until commit, including across backend instances.
        purchaseOrderRepository.lockTransaction(prefix);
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