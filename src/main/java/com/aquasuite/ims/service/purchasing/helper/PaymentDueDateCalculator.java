package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.enums.purchasing.ContractPaymentType;

import java.time.LocalDate;

/**
 * Hàm thuần tính ngày đến hạn thanh toán cho một lần nhập kho dựa trên điều khoản thanh toán snapshot trên PO.
 */
public final class PaymentDueDateCalculator {

    private PaymentDueDateCalculator() {
    }

    public static LocalDate calculate(
            LocalDate receiptDate,
            ContractPaymentType paymentType,
            Integer paymentDays,
            LocalDate settleByDate) {
        if (paymentType == null) {
            return null;
        }
        return switch (paymentType) {
            case ON_DELIVERY -> receiptDate;
            case NET_DAYS -> (receiptDate != null && paymentDays != null)
                    ? receiptDate.plusDays(paymentDays)
                    : null;
            case SETTLE_BY_DATE -> settleByDate;
        };
    }
}
