package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.service.purchasing.helper.PaymentDueDateCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PaymentDueDateCalculatorTest {

    @Test
    @DisplayName("Tính hạn thanh toán chuẩn cho ON_DELIVERY, NET_DAYS (cuối tháng & năm nhuận), SETTLE_BY_DATE và PO thủ công")
    void calculatesDueDatesAcrossAllPaymentModes() {
        LocalDate receipt = LocalDate.of(2028, 1, 31); // 2028 là năm nhuận (29/02)
        assertEquals(receipt,
                PaymentDueDateCalculator.calculate(receipt, ContractPaymentType.ON_DELIVERY, null, null));

        // 31/01/2028 + 30 ngày = 01/03/2028 (qua 29/02/2028)
        assertEquals(LocalDate.of(2028, 3, 1),
                PaymentDueDateCalculator.calculate(receipt, ContractPaymentType.NET_DAYS, 30, null));

        // + 365 ngày
        assertEquals(LocalDate.of(2029, 1, 30),
                PaymentDueDateCalculator.calculate(receipt, ContractPaymentType.NET_DAYS, 365, null));

        LocalDate settleDate = LocalDate.of(2028, 12, 31);
        assertEquals(settleDate,
                PaymentDueDateCalculator.calculate(receipt, ContractPaymentType.SETTLE_BY_DATE, null, settleDate));

        assertNull(PaymentDueDateCalculator.calculate(receipt, null, null, null));
    }
}
