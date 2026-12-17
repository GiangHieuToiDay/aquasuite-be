package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.inventory.SupplierStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateSupplierStatusRequest(
        @NotNull(message = "Trạng thái nhà cung cấp không được để trống")
        SupplierStatus status,

        boolean confirmCancelDraftPos
) {}
