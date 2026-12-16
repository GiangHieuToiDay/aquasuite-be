package com.aquasuite.ims.controller.catalog;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogDetailResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogPageResponse;
import com.aquasuite.ims.service.catalog.SalesCatalogQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller cung cấp danh mục bán hàng có phân trang server-side cho Showroom, POS và Báo giá.
 */
@RestController
@RequiredArgsConstructor
public class SalesCatalogController {

    private final SalesCatalogQueryService salesCatalogQueryService;

    @GetMapping({"/api/v1/sales/catalog-items/paged", "/api/v1/catalog/sales-items/paged"})
    public ResponseEntity<ApiResponse<SalesCatalogPageResponse>> getPagedCatalog(
            @RequestParam(defaultValue = "ALL") String tab,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "ALL") String priceRange,
            @RequestParam(defaultValue = "false") boolean inStockOnly,
            @RequestParam(defaultValue = "RECOMMENDED") String sortBy,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size
    ) {
        SalesCatalogPageResponse response = salesCatalogQueryService.getPagedCatalog(
                tab, keyword, brand, category, priceRange, inStockOnly, sortBy, page, size);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @GetMapping({"/api/v1/sales/catalog-items/detail/{idOrSku}", "/api/v1/catalog/sales-items/detail/{idOrSku}"})
    public ResponseEntity<ApiResponse<SalesCatalogDetailResponse>> getCatalogItemDetail(
            @PathVariable String idOrSku
    ) {
        SalesCatalogDetailResponse response = salesCatalogQueryService.getCatalogItemDetail(idOrSku);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
