package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.common.PageQuery;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogProductSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierStatusRequest;
import com.aquasuite.ims.dto.purchasing.request.UpsertSupplierProductRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierDeactivationCheckResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierDetailResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierProductResponse;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.service.purchasing.SupplierService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/purchasing/suppliers")
@PreAuthorize("hasRole('SHOP_OWNER')")
@RequiredArgsConstructor
public class SupplierController {

    private final SupplierService supplierService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ApiResponse<PageResponse<SupplierListItemResponse>> listSuppliers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) SupplierStatus status,
            @Valid @ModelAttribute PageQuery pageQuery
    ) {
        return ApiResponse.ok(
                supplierService.listSuppliers(keyword, status, pageQuery),
                "Lấy danh sách nhà cung cấp thành công");
    }

    @GetMapping("/product-options")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ApiResponse<List<CatalogProductSummaryDto>> getActiveProductOptions() {
        return ApiResponse.ok(
                supplierService.getActiveProductOptions(),
                "Lấy danh sách sản phẩm thành công");
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ApiResponse<SupplierDetailResponse> getSupplierDetail(@PathVariable UUID id) {
        return ApiResponse.ok(
                supplierService.getSupplierDetail(id),
                "Lấy chi tiết nhà cung cấp thành công");
    }

    @GetMapping("/{id}/deactivation-check")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ApiResponse<SupplierDeactivationCheckResponse> checkDeactivation(@PathVariable UUID id) {
        return ApiResponse.ok(
                supplierService.checkDeactivation(id),
                "Kiểm tra điều kiện ngừng hợp tác nhà cung cấp thành công");
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ResponseEntity<ApiResponse<SupplierDetailResponse>> createSupplier(
            @Valid @RequestBody CreateSupplierRequest request
    ) {
        SupplierDetailResponse created = supplierService.createSupplier(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, "Tạo nhà cung cấp thành công"));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ApiResponse<SupplierDetailResponse> updateSupplier(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSupplierRequest request
    ) {
        return ApiResponse.ok(
                supplierService.updateSupplier(id, request),
                "Cập nhật nhà cung cấp thành công");
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ApiResponse<SupplierDetailResponse> updateSupplierStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSupplierStatusRequest request
    ) {
        return ApiResponse.ok(
                supplierService.updateSupplierStatus(id, request),
                "Cập nhật trạng thái nhà cung cấp thành công");
    }

    @PutMapping("/{id}/products")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ApiResponse<SupplierProductResponse> upsertSupplierProduct(
            @PathVariable UUID id,
            @Valid @RequestBody UpsertSupplierProductRequest request
    ) {
        return ApiResponse.ok(
                supplierService.upsertSupplierProduct(id, request),
                "Cập nhật sản phẩm cung ứng thành công");
    }

    @DeleteMapping("/{id}/products/{productId}")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ApiResponse<Void> removeSupplierProduct(
            @PathVariable UUID id,
            @PathVariable UUID productId
    ) {
        supplierService.removeSupplierProduct(id, productId);
        return ApiResponse.ok(null, "Đã gỡ sản phẩm khỏi nhà cung cấp");
    }
}
