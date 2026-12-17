package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.dto.purchasing.request.CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;

public record RestockRequest(
        @NotEmpty @Size(max = 500) List<@NotNull @Valid CreatePurchaseOrderItemRequest> items) {

    public record Batch(
            @NotEmpty @Size(max = 500) List<@NotNull @Valid CreatePurchaseOrderRequest> groups) {}

    public record Confirmation(@NotNull @Size(max = 500) List<@NotNull UUID> approvedProductIds) {}
}
