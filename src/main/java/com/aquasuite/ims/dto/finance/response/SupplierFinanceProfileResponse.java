package com.aquasuite.ims.dto.finance.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SupplierFinanceProfileResponse(
        UUID supplierId,
        String supplierCode,
        String supplierName,
        String bankName,
        String bankBranch,
        String bankAccountNo,
        String bankAccountHolder,
        Integer defaultPaymentTermDays,
        BigDecimal creditLimit,
        String note,
        UUID updatedBy,
        OffsetDateTime updatedAt
) {}
