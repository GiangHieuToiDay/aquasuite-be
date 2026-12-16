package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SupplierInvoiceListItemResponse(
        UUID supplierInvoiceId,
        String systemInvoiceCode,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        UUID purchaseOrderId,
        String poCode,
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
        Boolean discrepancyApproved,
        SupplierInvoicePaymentStatus paymentStatus,
        SupplierInvoiceStatus status,
        boolean overdue,
        OffsetDateTime createdAt
) {}
