package com.aquasuite.ims.service.catalog;

import com.aquasuite.ims.dto.catalog.response.SalesCatalogDetailResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogPageResponse;

public interface SalesCatalogQueryService {

    SalesCatalogPageResponse getPagedCatalog(
            String tab,
            String keyword,
            String brand,
            String category,
            String priceRange,
            boolean inStockOnly,
            String sortBy,
            int page,
            int size
    );

    SalesCatalogDetailResponse getCatalogItemDetail(String idOrSku);
}
