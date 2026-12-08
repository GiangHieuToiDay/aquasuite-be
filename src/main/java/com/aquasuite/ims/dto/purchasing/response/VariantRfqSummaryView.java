package com.aquasuite.ims.dto.purchasing.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
public record VariantRfqSummaryView(
        UUID variantId,
        int openRfqCount,
        BigDecimal pendingRfqQty,
        String rfqState
) {
}
