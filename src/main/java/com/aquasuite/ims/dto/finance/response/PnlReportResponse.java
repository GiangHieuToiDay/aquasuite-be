package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Builder
public record PnlReportResponse(
        String formCode,
        String reportTitle,
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate previousFromDate,
        LocalDate previousToDate,
        BigDecimal grossRevenue,
        BigDecimal revenueDeductions,
        BigDecimal netRevenue,
        BigDecimal costOfGoodsSold,
        BigDecimal grossProfit,
        BigDecimal financialIncome,
        BigDecimal operatingExpenses,
        BigDecimal operatingProfit,
        BigDecimal profitBeforeTax,
        BigDecimal netProfitMarginPercent,
        String taxNote,
        List<PnlLineItemResponse> lines
) {}
