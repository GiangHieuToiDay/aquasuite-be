package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierQuotationFilterRequest {
    private String search;
    private UUID supplierId;
    private UUID rfqId;
    private SupplierQuotationStatus status;
    private Boolean expiredOnly;
    @Builder.Default
    private int page = 0;
    @Builder.Default
    private int size = 20;
}
