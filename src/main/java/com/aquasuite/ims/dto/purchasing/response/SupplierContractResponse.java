package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Builder
public record SupplierContractResponse(
        UUID supplierContractId,
        String contractCode,
        String contractNo,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        SupplierContractStatus status,
        SupplierContractEffectiveStatus effectiveStatus,
        LocalDate signedDate,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        ContractCommitmentType commitmentType,
        ContractPaymentType paymentType,
        Integer paymentDays,
        LocalDate paymentDueDate,
        String paymentNote,
        String currency,
        boolean priceIncludesVat,
        BigDecimal vatRate,
        BigDecimal maxTotalAmount,
        String deliveryTerms,
        String note,
        UUID sourceQuotationId,
        String sourceQuotationCode,
        UUID previousContractId,
        UUID createdBy,
        String createdByName,
        UUID verifiedBy,
        String verifiedByName,
        OffsetDateTime verifiedAt,
        UUID terminatedBy,
        String terminatedByName,
        OffsetDateTime terminatedAt,
        String terminateReason,
        UUID archivedBy,
        OffsetDateTime archivedAt,
        String archiveReason,
        Integer version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<ContractItemResponse> items,
        List<ContractAttachmentResponse> attachments,
        List<String> affectedDraftPoCodes,
        List<String> skippedMessages
) {
    @Builder
    public record ContractItemResponse(
            UUID supplierContractItemId,
            UUID variantId,
            String internalSku,
            String internalProductName,
            String internalUnit,
            String supplierItemCode,
            String supplierItemName,
            String uom,
            BigDecimal conversionFactor,
            BigDecimal unitPrice,
            BigDecimal convertedPreVatUnitCost,
            BigDecimal contractQty,
            String note,
            Integer sortOrder
    ) {
    }

    @Builder
    public record ContractAttachmentResponse(
            UUID attachmentId,
            UUID amendmentId,
            String kind,
            String fileName,
            String mimeType,
            Long fileSize,
            UUID uploadedBy,
            String uploadedByName,
            OffsetDateTime uploadedAt
    ) {
    }
}
