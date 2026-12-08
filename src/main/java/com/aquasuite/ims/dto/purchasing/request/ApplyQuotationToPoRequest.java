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
public class ApplyQuotationToPoRequest {

    @NotNull(message = "Báo giá NCC không được để trống")
    private UUID supplierQuotationId;

    @NotNull(message = "Version của PO không được để trống")
    private Integer version;
}
