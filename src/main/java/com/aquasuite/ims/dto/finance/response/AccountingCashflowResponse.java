package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
public record AccountingCashflowResponse(
        String granularity,
        LocalDate fromDate,
        LocalDate toDate,
        UUID cashAccountId,
        BigDecimal totalInflow,
        BigDecimal totalOutflow,
        BigDecimal netCashflow,
        List<AccountingCashflowPointResponse> points
) {}
