package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.ContractAlertType;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Builder
public record SupplierContractListItemResponse(
        UUID supplierContractId,
        String contractCode,
        String contractNo,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        SupplierContractStatus status,
        SupplierContractEffectiveStatus effectiveStatus,
        ContractCommitmentType commitmentType,
        ContractPaymentType paymentType,
        Integer paymentDays,
        LocalDate paymentDueDate,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        BigDecimal maxTotalAmount,
        int itemCount,
        int attachmentCount,
        BigDecimal valueProgressPercent,
        List<ContractAlertType> alertTypes,
        OffsetDateTime createdAt
) {
}
