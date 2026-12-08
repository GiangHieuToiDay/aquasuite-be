package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.purchasing.request.CreateContractAmendmentRequest;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierContractRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierContractActionRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierContractFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierContractRequest;
import com.aquasuite.ims.dto.purchasing.response.ApplicableContractResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractAlertResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractAmendmentResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractUsageResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationExcelPreviewResponse;
import com.aquasuite.ims.enums.purchasing.ContractAttachmentKind;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface SupplierContractService {

    SupplierContractResponse createDraft(CreateSupplierContractRequest request);

    SupplierContractResponse updateDraft(UUID id, UpdateSupplierContractRequest request);

    SupplierContractResponse getDetail(UUID id);

    PageResponse<SupplierContractListItemResponse> listContracts(SupplierContractFilterRequest filter);

    SupplierContractResponse createFromQuotation(UUID quotationId);

    SupplierContractResponse createNewVersion(UUID id);

    SupplierContractResponse activate(UUID id, SupplierContractActionRequest request);

    SupplierContractResponse archiveDraft(UUID id, SupplierContractActionRequest request);

    void deleteDraft(UUID id);

    SupplierContractResponse terminate(UUID id, SupplierContractActionRequest request);

    SupplierContractResponse.ContractAttachmentResponse uploadAttachment(
            UUID id, ContractAttachmentKind kind, UUID amendmentId, MultipartFile file);

    void deleteAttachment(UUID id, UUID attachmentId);

    StorageUploadPolicy.StoredObject downloadAttachment(UUID id, UUID attachmentId);

    SupplierQuotationExcelPreviewResponse previewExcelAttachment(UUID id, UUID attachmentId);

    SupplierContractAmendmentResponse createAmendment(UUID id, CreateContractAmendmentRequest request);

    List<SupplierContractAmendmentResponse> listAmendments(UUID id);

    SupplierContractUsageResponse getUsage(UUID id);

    List<ApplicableContractResponse> listApplicableContracts(UUID supplierId, List<UUID> variantIds);

    List<SupplierContractAlertResponse> listAlerts();
}
