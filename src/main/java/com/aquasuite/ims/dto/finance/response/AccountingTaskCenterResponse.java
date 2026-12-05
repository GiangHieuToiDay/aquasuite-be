package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

@Builder
public record AccountingTaskCenterResponse(
        OffsetDateTime generatedAt,
        long totalPendingTasks,
        long highPriorityCount,
        BigDecimal totalActionableAmount,
        List<AccountingTaskBucketResponse> buckets
) {}
