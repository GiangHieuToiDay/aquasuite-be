package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Builder
public record RevenueReportResponse(
        LocalDate fromDate,
        LocalDate toDate,
        String groupBy,
        long totalOrders,
        BigDecimal grossRevenue,
        BigDecimal discountAmount,
        BigDecimal netRevenue,
        BigDecimal cogs,
        BigDecimal grossProfit,
        BigDecimal grossMarginPercent,
        List<RevenueDimensionRowResponse> rows
) {}
