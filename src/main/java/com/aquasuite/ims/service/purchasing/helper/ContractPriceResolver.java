package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Kiểm tra điều kiện sử dụng hợp đồng nguyên tắc để tạo/confirm PO
 * và quy đổi đơn giá hợp đồng về đơn vị tồn kho trước VAT (4 chữ số thập phân).
 */
@Component
@RequiredArgsConstructor
public class ContractPriceResolver {

    private final ContractEffectiveStatusResolver effectiveStatusResolver;

    public record ResolvedContractMatch(
            SupplierContractItem sourceItem,
            BigDecimal resolvedUnitCost
    ) {
    }

    public record ContractLineResolution(
            Optional<ResolvedContractMatch> match,
            String skipReason
    ) {
    }

    public void assertContractUsableForPo(SupplierContract contract, LocalDate today) {
        if (contract == null) {
            throw new AppException(PurchasingErrorCode.SC_NOT_FOUND);
        }
        if (contract.getCurrency() != null && !"VND".equalsIgnoreCase(contract.getCurrency().trim())) {
            throw new AppException(PurchasingErrorCode.SC_CURRENCY_UNSUPPORTED);
        }
        SupplierContractEffectiveStatus eff = effectiveStatusResolver.resolve(contract, today);
        if (eff != SupplierContractEffectiveStatus.EFFECTIVE) {
            throw new AppException(PurchasingErrorCode.PO_CONTRACT_NOT_EFFECTIVE, eff.name());
        }
    }

    public ContractLineResolution resolveForVariant(SupplierContract contract, UUID variantId) {
        if (variantId == null) {
            return new ContractLineResolution(Optional.empty(), "SKU không hợp lệ");
        }
        SupplierContractItem item = contract.getItems() == null
                ? null
                : contract.getItems().stream()
                        .filter(it -> Objects.equals(it.getVariantId(), variantId))
                        .findFirst()
                        .orElse(null);
        if (item == null) {
            return new ContractLineResolution(
                    Optional.empty(),
                    "SKU này không nằm trong danh mục giá của hợp đồng nguyên tắc");
        }
        if (item.getConversionFactor() == null || item.getConversionFactor().compareTo(BigDecimal.ZERO) <= 0
                || item.getUnitPrice() == null) {
            return new ContractLineResolution(Optional.empty(), "Đơn giá hoặc hệ số quy đổi trên hợp đồng không hợp lệ");
        }

        BigDecimal unitCost = PriceConversion.toBaseUnitCost(
                item.getUnitPrice(),
                item.getConversionFactor(),
                contract.isPriceIncludesVat(),
                contract.getVatRate());
        return new ContractLineResolution(Optional.of(new ResolvedContractMatch(item, unitCost)), null);
    }
}
