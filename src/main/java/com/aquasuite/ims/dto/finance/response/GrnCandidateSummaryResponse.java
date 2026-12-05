package com.aquasuite.ims.dto.finance.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GrnCandidateSummaryResponse(
        UUID goodsReceiptId,
        String receiptCode,
        LocalDate receiptDate,
        String status,
        BigDecimal totalAmount,
        String supplierInvoiceNo,
        boolean alreadyLinkedToInvoice
) {}
