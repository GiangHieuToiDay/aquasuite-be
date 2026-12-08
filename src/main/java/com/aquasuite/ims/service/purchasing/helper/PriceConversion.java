package com.aquasuite.ims.service.purchasing.helper;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Hàm dùng chung quy đổi đơn giá NCC về giá trước VAT cho 1 đơn vị tồn kho (4 số lẻ HALF_UP)
 * và tính thành tiền dòng (2 số lẻ HALF_UP), đồng bộ tuyệt đối giữa Báo giá, Hợp đồng, PO và GRN.
 */
public final class PriceConversion {

    private PriceConversion() {
    }

    public static BigDecimal toBaseUnitCost(
            BigDecimal unitPrice,
            BigDecimal conversionFactor,
            boolean priceIncludesVat,
            BigDecimal vatRate) {
        if (unitPrice == null || conversionFactor == null || conversionFactor.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        BigDecimal divisor = conversionFactor;
        if (priceIncludesVat && vatRate != null && vatRate.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal vatMultiplier = BigDecimal.ONE.add(
                    vatRate.divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP));
            divisor = conversionFactor.multiply(vatMultiplier);
        }
        return unitPrice.divide(divisor, 4, RoundingMode.HALF_UP);
    }

    public static BigDecimal roundLineAmount(BigDecimal quantity, BigDecimal unitCost) {
        if (quantity == null || unitCost == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
    }
}
