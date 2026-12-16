package com.aquasuite.ims.dto.catalog.response;

import lombok.Builder;

import java.util.List;

@Builder
public record SalesCatalogPageResponse(
        List<SalesCatalogItemResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        long totalRegularCount,
        long totalComboCount,
        List<CategoryCount> categories,
        List<String> brands,
        List<SalesCatalogItemResponse> featuredItems
) {
    @Builder
    public record CategoryCount(
            String name,
            long count
    ) {}
}
