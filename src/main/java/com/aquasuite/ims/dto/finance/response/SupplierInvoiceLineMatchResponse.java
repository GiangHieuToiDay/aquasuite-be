package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.LineMatchStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SupplierInvoiceLineMatchResponse(
        UUID supplierInvoiceItemId,
        UUID purchaseOrderItemId,
        UUID variantId,
        String sku,
        String itemName,
        String unit,
        BigDecimal poQtySnapshot,
        BigDecimal grnQtySnapshot,
        BigDecimal invoicedQty,
        BigDecimal poUnitCostSnapshot,
        BigDecimal invoicedUnitCost,
        BigDecimal discountAmount,
        BigDecimal vatRate,
        BigDecimal vatAmount,
        BigDecimal allocatedLandedCost,
        BigDecimal lineTotal,
        LineMatchStatus lineMatchStatus,
        String matchNote
) {}
