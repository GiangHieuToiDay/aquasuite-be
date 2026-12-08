package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PurchaseOrderListItemResponse {
    private UUID purchaseOrderId;
    private String poCode;
    private UUID supplierId;
    private String supplierName;
    private String supplierCode;
    private String warehouseCode;
    private PurchaseOrderStatus status;
    private UUID supplierQuotationId;
    private UUID supplierContractId;
    private com.aquasuite.ims.enums.purchasing.ContractPaymentType paymentType;
    private LocalDate orderDate;
    private LocalDate expectedDate;
    private BigDecimal totalAmount;
    private Integer totalItems;
    private String createdByName;
    private OffsetDateTime createdAt;
}