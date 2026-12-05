package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;

@Builder
public record AccountingTaskBucketResponse(
        String bucketCode,
        String bucketTitle,
        String description,
        long totalCount,
        BigDecimal totalAmount,
        String priority,
        String targetRoute,
        List<AccountingTaskItemResponse> items
) {}
