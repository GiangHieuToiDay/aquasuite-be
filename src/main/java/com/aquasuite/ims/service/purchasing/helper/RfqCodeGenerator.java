package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class RfqCodeGenerator {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private final QuotationRequestRepository quotationRequestRepository;
    private Clock purchasingClock = Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Autowired(required = false)
    public void setPurchasingClock(@Qualifier("purchasingClock") Clock purchasingClock) {
        if (purchasingClock != null) {
            this.purchasingClock = purchasingClock;
        }
    }

    public synchronized String generateRfqCode() {
        String monthPart = YearMonth.now(purchasingClock).format(MONTH_FMT);
        String prefix = "RFQ-" + monthPart + "-";
        Optional<String> maxCode = quotationRequestRepository.findMaxRfqCodeWithPrefix(prefix + "%");
        int nextSeq = 1;
        if (maxCode.isPresent()) {
            String code = maxCode.get();
            int lastDash = code.lastIndexOf('-');
            if (lastDash >= 0 && lastDash + 1 < code.length()) {
                try {
                    nextSeq = Integer.parseInt(code.substring(lastDash + 1)) + 1;
                } catch (NumberFormatException ignored) {
                    nextSeq = 1;
                }
            }
        }
        return String.format("%s%04d", prefix, nextSeq);
    }
}
