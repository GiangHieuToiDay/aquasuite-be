package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PoMatchingCandidateResponse(
        UUID purchaseOrderId,
        String poCode,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        PurchaseOrderStatus status,
        LocalDate orderDate,
        LocalDate expectedDate,
        BigDecimal totalAmount,
        List<GrnCandidateSummaryResponse> confirmedGrns,
        List<PoItemMatchingCandidateResponse> items
) {}
