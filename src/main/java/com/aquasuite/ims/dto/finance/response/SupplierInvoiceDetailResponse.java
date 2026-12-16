package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SupplierInvoiceDetailResponse(
        UUID supplierInvoiceId,
        String systemInvoiceCode,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        String supplierTaxCode,
        UUID purchaseOrderId,
        String poCode,
        List<UUID> linkedGrnIds,
        List<String> linkedGrnCodes,
        String supplierInvoiceNo,
        String invoiceSymbol,
        LocalDate invoiceDate,
        LocalDate dueDate,
        BigDecimal goodsSubtotal,
        BigDecimal discountAmount,
        BigDecimal vatAmount,
        BigDecimal landedCostAmount,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal remainingAmount,
        ThreeWayMatchStatus matchingStatus,
        Map<String, Object> matchingSummary,
        Boolean discrepancyApproved,
        String discrepancyApprovalNote,
        UUID discrepancyApprovedBy,
        OffsetDateTime discrepancyApprovedAt,
        SupplierInvoicePaymentStatus paymentStatus,
        SupplierInvoiceStatus status,
        String attachmentUrl,
        String note,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<SupplierInvoiceLineMatchResponse> items,
        List<SupplierPaymentHistoryItemResponse> paymentHistory
) {}
