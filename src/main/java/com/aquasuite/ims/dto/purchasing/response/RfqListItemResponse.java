package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.RfqStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
public record RfqListItemResponse(
        UUID rfqId,
        String rfqCode,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        RfqStatus status,
        int itemCount,
        BigDecimal totalQuantity,
        OffsetDateTime sentAt,
        UUID createdBy,
        String createdByName,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
