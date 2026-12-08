package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
public record ApplicableContractResponse(
        UUID supplierContractId,
        String contractCode,
        String contractNo,
        UUID supplierId,
        String supplierName,
        ContractCommitmentType commitmentType,
        ContractPaymentType paymentType,
        Integer paymentDays,
        LocalDate paymentDueDate,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        BigDecimal maxTotalAmount,
        BigDecimal remainingAmount,
        List<ApplicableItemRow> items
) {
    @Builder
    public record ApplicableItemRow(
            UUID supplierContractItemId,
            UUID variantId,
            String internalSku,
            String internalProductName,
            String internalUnit,
            String uom,
            BigDecimal conversionFactor,
            BigDecimal convertedPreVatUnitCost,
            BigDecimal contractQty,
            BigDecimal remainingQty
    ) {
    }
}
