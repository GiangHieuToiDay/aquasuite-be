package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierQuotationRequest;
import com.aquasuite.ims.dto.purchasing.request.MapSupplierQuotationVariantRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierQuotationActionRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierQuotationFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierQuotationRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationExcelPreviewResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierVariantMappingResponse;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface SupplierQuotationService {

    SupplierQuotationResponse createDraft(CreateSupplierQuotationRequest request);

    SupplierQuotationResponse updateDraft(UUID id, UpdateSupplierQuotationRequest request);

    SupplierQuotationResponse getDetail(UUID id);

    PageResponse<SupplierQuotationListItemResponse> listQuotations(SupplierQuotationFilterRequest filter);

    SupplierQuotationResponse.SupplierQuotationAttachmentResponse uploadAttachment(UUID id, MultipartFile file);

    void deleteAttachment(UUID id, UUID attachmentId);

    StorageUploadPolicy.StoredObject downloadAttachment(UUID id, UUID attachmentId);

    SupplierQuotationExcelPreviewResponse previewExcelAttachment(UUID id, UUID attachmentId);

    SupplierQuotationResponse verifyAndActivate(UUID id, SupplierQuotationActionRequest request);

    SupplierQuotationResponse acceptQuotation(UUID id, SupplierQuotationActionRequest request);

    SupplierQuotationResponse archiveQuotation(UUID id, SupplierQuotationActionRequest request);

    SupplierQuotationResponse cloneQuotation(UUID id);

    SupplierQuotationResponse mapItemVariant(UUID quotationId, UUID itemId, MapSupplierQuotationVariantRequest request);

    List<SupplierVariantMappingResponse> listVariantMappings(UUID supplierId);
}
