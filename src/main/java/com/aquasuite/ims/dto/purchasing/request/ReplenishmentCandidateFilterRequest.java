package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReplenishmentCandidateFilterRequest {
    private UUID supplierId;
    private UUID categoryId;
    @Builder.Default
    private StockConditionFilter stockCondition = StockConditionFilter.LOW_STOCK;
    private BigDecimal thresholdQty;
    private String keyword;
    @Builder.Default
    private boolean includeUnlinkedSkus = false;
    @Builder.Default
    private int page = 0;
    @Builder.Default
    private int size = 12;
}
