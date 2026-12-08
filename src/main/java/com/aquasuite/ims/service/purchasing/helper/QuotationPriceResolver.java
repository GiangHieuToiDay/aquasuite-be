package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.service.purchasing.impl.SupplierQuotationServiceImpl;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Chuẩn hóa quy đổi giá & chọn bậc số lượng tối thiểu (MOQ) khi tạo hoặc áp báo giá NCC vào PO:
 * <ul>
 *   <li>Chuyển SL đặt (ĐVT kho) về ĐVT NCC: {@code qtyInSupplierUom = poQty / conversionFactor}</li>
 *   <li>Chọn dòng cùng {@code variantId} có {@code min_qty} lớn nhất mà vẫn {@code <= qtyInSupplierUom}</li>
 *   <li>Quy đổi đơn giá về giá trước VAT / 1 ĐVT kho, làm tròn {@code HALF_UP} 4 chữ số thập phân</li>
 * </ul>
 */
@Component
public class QuotationPriceResolver {

    public record ResolvedMatch(
            SupplierQuotationItem sourceItem,
            BigDecimal resolvedUnitCost
    ) {
    }

    public record LineResolution(
            Optional<ResolvedMatch> match,
            String skipReason
    ) {
    }

    public void assertQuotationUsableForPo(SupplierQuotation quotation, LocalDate today) {
        if (quotation == null) {
            throw new AppException(PurchasingErrorCode.SQ_NOT_FOUND);
        }
        if (quotation.getStatus() != SupplierQuotationStatus.ACCEPTED) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_NOT_ACCEPTED);
        }
        if (quotation.getValidUntil() != null && quotation.getValidUntil().isBefore(today)) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_NO_LONGER_VALID);
        }
        if (quotation.getCurrency() != null && !"VND".equalsIgnoreCase(quotation.getCurrency().trim())) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_CURRENCY_UNSUPPORTED);
        }
    }

    public LineResolution resolveForVariant(
            SupplierQuotation quotation,
            UUID variantId,
            BigDecimal poQuantity) {
        if (variantId == null || poQuantity == null || poQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            return new LineResolution(Optional.empty(), "Số lượng hoặc SKU không hợp lệ");
        }
        List<SupplierQuotationItem> matchingItems = quotation.getItems().stream()
                .filter(it -> Objects.equals(it.getVariantId(), variantId))
                .toList();
        if (matchingItems.isEmpty()) {
            return new LineResolution(Optional.empty(), "Báo giá chưa có SKU này (hoặc dòng hàng chưa được map SKU)");
        }

        SupplierQuotationItem bestTier = matchingItems.stream()
                .filter(it -> it.getConversionFactor() != null
                        && it.getConversionFactor().compareTo(BigDecimal.ZERO) > 0
                        && it.getMinQty() != null)
                .filter(it -> {
                    BigDecimal qtyInSupplierUom = poQuantity.divide(
                            it.getConversionFactor(), 6, RoundingMode.HALF_UP);
                    return it.getMinQty().compareTo(qtyInSupplierUom) <= 0;
                })
                .max(Comparator.comparing(SupplierQuotationItem::getMinQty))
                .orElse(null);

        if (bestTier == null) {
            return new LineResolution(
                    Optional.empty(),
                    "Số lượng đặt chưa đạt mức tối thiểu (MOQ) trên báo giá NCC");
        }

        BigDecimal unitCost = PriceConversion.toBaseUnitCost(
                bestTier.getUnitPrice(),
                bestTier.getConversionFactor(),
                quotation.isPriceIncludesVat(),
                quotation.getVatRate());

        return new LineResolution(Optional.of(new ResolvedMatch(bestTier, unitCost)), null);
    }
}
