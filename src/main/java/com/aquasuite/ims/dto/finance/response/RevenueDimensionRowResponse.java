package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;

@Builder
public record RevenueDimensionRowResponse(
        String dimensionKey,
        String dimensionLabel,
        long orderCount,
        BigDecimal quantitySold,
        BigDecimal grossRevenue,
        BigDecimal discountAmount,
        BigDecimal netRevenue,
        BigDecimal cogs,
        BigDecimal grossProfit,
        BigDecimal grossMarginPercent,
        BigDecimal revenueSharePercent
) {}
