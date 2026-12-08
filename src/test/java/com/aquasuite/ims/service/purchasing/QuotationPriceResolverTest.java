package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.service.purchasing.helper.QuotationPriceResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuotationPriceResolverTest {

    private final QuotationPriceResolver resolver = new QuotationPriceResolver();

    @Test
    @DisplayName("Quy đổi ĐVT thùng -> cái, tách VAT 10% ra 4 số lẻ và chọn bậc MOQ lớn nhất phù hợp")
    void resolvesHighestMatchingMoqTierWithUomAndVatConversion() {
        UUID variantId = UUID.randomUUID();
        UUID tier1Id = UUID.randomUUID();
        UUID tier2Id = UUID.randomUUID();

        SupplierQuotation sq = SupplierQuotation.builder()
                .supplierQuotationId(UUID.randomUUID())
                .supplierId(UUID.randomUUID())
                .status(SupplierQuotationStatus.ACCEPTED)
                .quotationDate(LocalDate.now())
                .validUntil(LocalDate.now().plusDays(7))
                .currency("VND")
                .priceIncludesVat(true)
                .vatRate(BigDecimal.TEN)
                .build();

        // Bậc 1: mua >= 1 thùng (10 cái), giá 1,000,000 / thùng (gồm VAT) -> 90,909.0909 / cái trước VAT
        sq.addItem(SupplierQuotationItem.builder()
                .supplierQuotationItemId(tier1Id)
                .variantId(variantId)
                .supplierItemName("Vòi lavabo")
                .uom("thùng")
                .conversionFactor(BigDecimal.TEN)
                .minQty(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000"))
                .build());

        // Bậc 2: mua >= 5 thùng (50 cái), giá 950,000 / thùng (gồm VAT) -> 86,363.6364 / cái trước VAT
        sq.addItem(SupplierQuotationItem.builder()
                .supplierQuotationItemId(tier2Id)
                .variantId(variantId)
                .supplierItemName("Vòi lavabo")
                .uom("thùng")
                .conversionFactor(BigDecimal.TEN)
                .minQty(BigDecimal.valueOf(5))
                .unitPrice(new BigDecimal("950000"))
                .build());

        // Đặt 60 cái (= 6 thùng >= 5 thùng) -> chọn tier 2
        var resTier2 = resolver.resolveForVariant(sq, variantId, BigDecimal.valueOf(60));
        assertTrue(resTier2.match().isPresent());
        assertEquals(tier2Id, resTier2.match().get().sourceItem().getSupplierQuotationItemId());
        assertEquals(new BigDecimal("86363.6364"), resTier2.match().get().resolvedUnitCost());

        // Đặt 20 cái (= 2 thùng) -> chọn tier 1
        var resTier1 = resolver.resolveForVariant(sq, variantId, BigDecimal.valueOf(20));
        assertTrue(resTier1.match().isPresent());
        assertEquals(tier1Id, resTier1.match().get().sourceItem().getSupplierQuotationItemId());
        assertEquals(new BigDecimal("90909.0909"), resTier1.match().get().resolvedUnitCost());

        // Đặt 5 cái (= 0.5 thùng < MOQ 1) -> skip với lý do MOQ rõ ràng
        var resBelowMoq = resolver.resolveForVariant(sq, variantId, BigDecimal.valueOf(5));
        assertTrue(resBelowMoq.match().isEmpty());
        assertTrue(resBelowMoq.skipReason().contains("MOQ"));
    }

    @Test
    @DisplayName("Chặn tạo PO từ báo giá chưa ACCEPTED hoặc đã hết hạn hoặc ngoại tệ khác VND")
    void rejectsNonAcceptedExpiredOrForeignCurrencyQuotation() {
        SupplierQuotation activeOnly = SupplierQuotation.builder()
                .status(SupplierQuotationStatus.ACTIVE)
                .quotationDate(LocalDate.now())
                .currency("VND")
                .build();
        AppException ex1 = assertThrows(AppException.class,
                () -> resolver.assertQuotationUsableForPo(activeOnly, LocalDate.now()));
        assertEquals(PurchasingErrorCode.PO_QUOTATION_NOT_ACCEPTED.getCode(), ex1.getErrorCode().getCode());

        SupplierQuotation expired = SupplierQuotation.builder()
                .status(SupplierQuotationStatus.ACCEPTED)
                .quotationDate(LocalDate.now().minusDays(10))
                .validUntil(LocalDate.now().minusDays(1))
                .currency("VND")
                .build();
        AppException ex2 = assertThrows(AppException.class,
                () -> resolver.assertQuotationUsableForPo(expired, LocalDate.now()));
        assertEquals(PurchasingErrorCode.PO_QUOTATION_NO_LONGER_VALID.getCode(), ex2.getErrorCode().getCode());

        SupplierQuotation usd = SupplierQuotation.builder()
                .status(SupplierQuotationStatus.ACCEPTED)
                .quotationDate(LocalDate.now())
                .currency("USD")
                .build();
        AppException ex3 = assertThrows(AppException.class,
                () -> resolver.assertQuotationUsableForPo(usd, LocalDate.now()));
        assertEquals(PurchasingErrorCode.PO_QUOTATION_CURRENCY_UNSUPPORTED.getCode(), ex3.getErrorCode().getCode());
    }
}
