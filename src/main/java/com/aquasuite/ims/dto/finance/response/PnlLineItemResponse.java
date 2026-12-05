package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;

@Builder
public record PnlLineItemResponse(
        String lineCode,
        String lineName,
        String formulaNote,
        BigDecimal currentPeriodAmount,
        BigDecimal previousPeriodAmount,
        BigDecimal changeAmount,
        BigDecimal changePercent,
        BigDecimal revenueSharePercent,
        boolean drilldownAvailable,
        String detailNote
) {}
