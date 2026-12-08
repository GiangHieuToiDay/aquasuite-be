package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.ContractAlertType;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
public record SupplierContractAlertResponse(
        UUID supplierContractId,
        String contractCode,
        String contractNo,
        UUID supplierId,
        String supplierName,
        ContractCommitmentType commitmentType,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        long daysRemaining,
        BigDecimal valueProgressPercent,
        BigDecimal maxSkuProgressPercent,
        List<ContractAlertType> alertTypes,
        List<String> messages
) {
}
