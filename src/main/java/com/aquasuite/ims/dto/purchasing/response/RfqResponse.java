package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.RfqStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Chi tiết Yêu cầu báo giá (RFQ). Không chứa giá nhập (bảo mật cho SALES_STAFF).
 */
@Builder
public record RfqResponse(
        UUID rfqId,
        String rfqCode,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        String supplierPhone,
        RfqStatus status,
        String messageText,
        String note,
        OffsetDateTime sentAt,
        UUID createdBy,
        String createdByName,
        Integer version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<RfqItemResponse> items
) {
    @Builder
    public record RfqItemResponse(
            UUID rfqItemId,
            UUID variantId,
            String sku,
            String productName,
            String unit,
            BigDecimal quantity,
            String note,
            Integer sortOrder
    ) {
    }
}
