package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Builder
public record DebtAgingPartnerRowResponse(
        UUID partnerId,
        String partnerCode,
        String partnerName,
        String phone,
        long openInvoiceCount,
        LocalDate earliestDueDate,
        long maxOverdueDays,
        BigDecimal currentAmount,
        BigDecimal overdue1To30,
        BigDecimal overdue31To60,
        BigDecimal overdue61To90,
        BigDecimal overdueOver90,
        BigDecimal totalRemaining
) {}
