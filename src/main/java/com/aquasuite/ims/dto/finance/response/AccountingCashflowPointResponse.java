package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;

@Builder
public record AccountingCashflowPointResponse(
        String periodKey,
        String periodLabel,
        BigDecimal inflow,
        BigDecimal outflow,
        BigDecimal netFlow
) {}
