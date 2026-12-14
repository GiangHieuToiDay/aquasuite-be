package com.aquasuite.ims.service.purchasing;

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

import java.util.List;
import java.util.UUID;

public interface SupplierService {

    PageResponse<SupplierListItemResponse> listSuppliers(String keyword, SupplierStatus status, PageQuery pageQuery);

    SupplierDetailResponse getSupplierDetail(UUID supplierId);

    SupplierDeactivationCheckResponse checkDeactivation(UUID supplierId);

    SupplierDetailResponse createSupplier(CreateSupplierRequest request);

    SupplierDetailResponse updateSupplier(UUID supplierId, UpdateSupplierRequest request);

    SupplierDetailResponse updateSupplierStatus(UUID supplierId, UpdateSupplierStatusRequest request);

    SupplierProductResponse upsertSupplierProduct(UUID supplierId, UpsertSupplierProductRequest request);

    void removeSupplierProduct(UUID supplierId, UUID productId);

    List<CatalogProductSummaryDto> getActiveProductOptions();
}
