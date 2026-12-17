package com.aquasuite.ims.dto.purchasing.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Builder
public record SupplierProductResponse(
        UUID productId,
        String productCode,
        String productName,
        String productStatus,
        String supplierSku,
        BigDecimal lastSupplyPrice,
        Instant createdAt
) {}
