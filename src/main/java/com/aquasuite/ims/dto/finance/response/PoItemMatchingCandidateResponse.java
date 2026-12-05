package com.aquasuite.ims.dto.finance.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PoItemMatchingCandidateResponse(
        UUID purchaseOrderItemId,
        UUID variantId,
        String sku,
        String productName,
        String unit,
        BigDecimal quantityOrdered,
        BigDecimal quantityReceived,
        BigDecimal quantityAlreadyInvoiced,
        BigDecimal remainingToInvoiceQty,
        BigDecimal unitCost
) {}
