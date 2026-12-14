package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.inventory.SupplierStatus;
import lombok.Builder;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Builder
public record SupplierDetailResponse(
        UUID supplierId,
        String supplierCode,
        String supplierName,
        String contactName,
        String phone,
        String email,
        String address,
        String taxCode,
        SupplierStatus status,
        int activePoCount,
        int draftPoCount,
        int totalPoCount,
        Instant createdAt,
        Instant updatedAt,
        List<SupplierProductResponse> products
) {}
