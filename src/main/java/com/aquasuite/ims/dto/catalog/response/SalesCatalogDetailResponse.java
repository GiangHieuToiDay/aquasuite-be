package com.aquasuite.ims.dto.catalog.response;

import lombok.Builder;

import java.util.List;

@Builder
public record SalesCatalogDetailResponse(
        SalesCatalogItemResponse item,
        List<SalesCatalogItemResponse> componentItems,
        List<SalesCatalogItemResponse> relatedItems
) {}
