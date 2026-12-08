package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MapSupplierQuotationVariantRequest {
    @NotNull(message = "SKU nội bộ (variantId) không được để trống")
    private UUID variantId;
    private Integer version;
}
