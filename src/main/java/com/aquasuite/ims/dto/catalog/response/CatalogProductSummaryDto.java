package com.aquasuite.ims.dto.catalog.response;

import lombok.Builder;

import java.util.UUID;

/** Public product projection for consumers outside Catalog. */
@Builder
public record CatalogProductSummaryDto(
        UUID productId,
        String productCode,
        String productName,
        String productType,
        String status
) {}
