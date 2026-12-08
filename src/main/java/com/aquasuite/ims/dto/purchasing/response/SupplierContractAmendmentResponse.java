package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.ContractAmendmentField;
import lombok.Builder;

import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
public record SupplierContractAmendmentResponse(
        UUID amendmentId,
        UUID supplierContractId,
        UUID supplierContractItemId,
        ContractAmendmentField fieldName,
        String oldValue,
        String newValue,
        String reason,
        UUID createdBy,
        String createdByName,
        OffsetDateTime createdAt
) {
}
