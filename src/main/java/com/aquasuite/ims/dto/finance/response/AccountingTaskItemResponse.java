package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
public record AccountingTaskItemResponse(
        String bucketCode,
        UUID itemId,
        String documentCode,
        String title,
        String subtitle,
        String counterpartyName,
        BigDecimal amount,
        LocalDate dueDate,
        OffsetDateTime createdAt,
        String priority,
        String statusLabel,
        boolean requiresOwnerAction,
        String targetRoute
) {}
