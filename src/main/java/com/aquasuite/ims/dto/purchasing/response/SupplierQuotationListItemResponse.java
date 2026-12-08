package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import lombok.Builder;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
public record SupplierQuotationListItemResponse(
        UUID supplierQuotationId,
        String quotationCode,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        UUID rfqId,
        String rfqCode,
        String supplierQuoteNo,
        SupplierQuotationStatus status,
        boolean expired,
        boolean lockedByPo,
        LocalDate quotationDate,
        LocalDate validUntil,
        int itemCount,
        int attachmentCount,
        boolean priceIncludesVat,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
