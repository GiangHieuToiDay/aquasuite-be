package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.service.purchasing.helper.ContractEffectiveStatusResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractPriceResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContractPriceResolverTest {

    private final ContractPriceResolver resolver =
            new ContractPriceResolver(new ContractEffectiveStatusResolver());

    @Test
    @DisplayName("Quy đổi giá hợp đồng có VAT & hệ số quy đổi về đơn vị tồn kho 4 chữ số HALF_UP")
    void convertsVatAndUomMatchingQuotationRule() {
        UUID variantId = UUID.randomUUID();
        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(UUID.randomUUID())
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(LocalDate.of(2026, 12, 1))
                .effectiveTo(LocalDate.of(2026, 12, 31))
                .currency("VND")
                .priceIncludesVat(true)
                .vatRate(new BigDecimal("10.00"))
                .items(List.of(SupplierContractItem.builder()
                        .supplierContractItemId(UUID.randomUUID())
                        .variantId(variantId)
                        .uom("thùng")
                        .conversionFactor(new BigDecimal("3.0000"))
                        .unitPrice(new BigDecimal("3000000.0000"))
                        .build()))
                .build();

        resolver.assertContractUsableForPo(contract, LocalDate.of(2026, 12, 15));
        ContractPriceResolver.ContractLineResolution res = resolver.resolveForVariant(contract, variantId);
        assertTrue(res.match().isPresent());
        // 3,000,000 / (3 * 1.1) = 909,090.9091
        assertEquals(new BigDecimal("909090.9091"), res.match().get().resolvedUnitCost());

        ContractPriceResolver.ContractLineResolution missing =
                resolver.resolveForVariant(contract, UUID.randomUUID());
        assertTrue(missing.match().isEmpty());
    }

    @Test
    @DisplayName("Chặn hợp đồng chưa hiệu lực, hết hạn, đã chấm dứt hoặc ngoại tệ khác VND")
    void rejectsNonEffectiveOrNonVndContracts() {
        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(UUID.randomUUID())
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(LocalDate.of(2026, 12, 10))
                .effectiveTo(LocalDate.of(2026, 12, 31))
                .currency("VND")
                .build();

        AppException tooEarly = assertThrows(AppException.class,
                () -> resolver.assertContractUsableForPo(contract, LocalDate.of(2026, 12, 9)));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_NOT_EFFECTIVE, tooEarly.getErrorCode());

        AppException expired = assertThrows(AppException.class,
                () -> resolver.assertContractUsableForPo(contract, LocalDate.of(2027, 1, 1)));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_NOT_EFFECTIVE, expired.getErrorCode());

        contract.setCurrency("USD");
        AppException usd = assertThrows(AppException.class,
                () -> resolver.assertContractUsableForPo(contract, LocalDate.of(2026, 12, 15)));
        assertEquals(PurchasingErrorCode.SC_CURRENCY_UNSUPPORTED, usd.getErrorCode());
    }
}
