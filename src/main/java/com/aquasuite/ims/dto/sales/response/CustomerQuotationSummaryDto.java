package com.aquasuite.ims.dto.sales.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Builder
public record CustomerQuotationSummaryDto(
        UUID quotationId,
        String quotationCode,
        Integer revisionNo,
        String projectName,
        LocalDate quotationDate,
        LocalDate validUntil,
        String status,
        BigDecimal totalAmount,
        UUID orderId,
        String orderCode
) {}
