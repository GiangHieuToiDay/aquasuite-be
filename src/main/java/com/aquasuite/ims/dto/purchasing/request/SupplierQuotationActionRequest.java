package com.aquasuite.ims.dto.purchasing.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierQuotationActionRequest {
    private Integer version;
    private String reason;
}
