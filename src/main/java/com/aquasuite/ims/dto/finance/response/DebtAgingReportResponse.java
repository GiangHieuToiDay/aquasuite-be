package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Builder
public record DebtAgingReportResponse(
        String agingType,
        LocalDate asOfDate,
        int totalPartners,
        long totalOpenInvoices,
        BigDecimal totalCurrentAmount,
        BigDecimal totalOverdue1To30,
        BigDecimal totalOverdue31To60,
        BigDecimal totalOverdue61To90,
        BigDecimal totalOverdueOver90,
        BigDecimal grandTotalRemaining,
        List<DebtAgingPartnerRowResponse> rows
) {}
