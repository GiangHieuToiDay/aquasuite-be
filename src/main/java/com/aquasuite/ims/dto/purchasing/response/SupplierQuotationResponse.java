package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Builder
public record SupplierQuotationResponse(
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
        String currency,
        boolean priceIncludesVat,
        BigDecimal vatRate,
        String paymentTerms,
        Integer leadTimeDays,
        String deliveryTerms,
        String note,
        UUID createdBy,
        String createdByName,
        UUID verifiedBy,
        String verifiedByName,
        OffsetDateTime verifiedAt,
        UUID acceptedBy,
        String acceptedByName,
        OffsetDateTime acceptedAt,
        UUID archivedBy,
        OffsetDateTime archivedAt,
        String archiveReason,
        UUID clonedFromId,
        UUID linkedContractId,
        String linkedContractCode,
        Integer version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<SupplierQuotationItemResponse> items,
        List<SupplierQuotationAttachmentResponse> attachments
) {
    @Builder
    public record SupplierQuotationItemResponse(
            UUID supplierQuotationItemId,
            UUID rfqItemId,
            UUID variantId,
            String internalSku,
            String internalProductName,
            String internalUnit,
            String supplierItemCode,
            String supplierItemName,
            String uom,
            BigDecimal conversionFactor,
            BigDecimal minQty,
            BigDecimal unitPrice,
            BigDecimal convertedPreVatUnitCost,
            Integer leadTimeDays,
            String note,
            Integer sortOrder
    ) {
    }

    @Builder
    public record SupplierQuotationAttachmentResponse(
            UUID attachmentId,
            String fileName,
            String mimeType,
            long fileSize,
            UUID uploadedBy,
            String uploadedByName,
            OffsetDateTime uploadedAt
    ) {
    }
}
