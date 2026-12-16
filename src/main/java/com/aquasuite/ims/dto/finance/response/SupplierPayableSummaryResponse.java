package com.aquasuite.ims.dto.finance.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SupplierPayableSummaryResponse(
        UUID supplierId,
        String supplierCode,
        String supplierName,
        String taxCode,
        String phone,
        String email,
        String bankName,
        String bankAccountNo,
        String bankAccountHolder,
        Integer defaultPaymentTermDays,
        BigDecimal totalInvoiced,
        BigDecimal totalPaid,
        BigDecimal totalRemaining,
        BigDecimal overdueAmount,
        BigDecimal dueSoonAmount,
        int openInvoiceCount,
        int mismatchedInvoiceCount
) {}
