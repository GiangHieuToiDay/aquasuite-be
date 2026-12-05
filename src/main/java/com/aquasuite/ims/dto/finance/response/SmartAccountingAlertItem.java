package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;

@Builder
public record SmartAccountingAlertItem(
        String alertCode,
        String severity,
        String title,
        String description,
        long count,
        BigDecimal amount,
        String targetRoute
) {}
