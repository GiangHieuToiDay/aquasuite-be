package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.common.ApiResponse;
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
import com.aquasuite.ims.enums.purchasing.ContractAlertType;
import com.aquasuite.ims.enums.purchasing.ContractAttachmentKind;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import com.aquasuite.ims.service.purchasing.SupplierContractService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/purchasing/supplier-contracts")
@PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
@RequiredArgsConstructor
public class SupplierContractController {

    private final SupplierContractService contractService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<SupplierContractListItemResponse>>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) SupplierContractEffectiveStatus effectiveStatus,
            @RequestParam(required = false) ContractCommitmentType commitmentType,
            @RequestParam(required = false) ContractAlertType alertType,
            @RequestParam(required = false) Integer expiringWithinDays,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        SupplierContractFilterRequest filter = SupplierContractFilterRequest.builder()
                .search(search)
                .supplierId(supplierId)
                .effectiveStatus(effectiveStatus)
                .commitmentType(commitmentType)
                .alertType(alertType)
                .expiringWithinDays(expiringWithinDays)
                .page(page)
                .size(size)
                .build();
        return ResponseEntity.ok(ApiResponse.ok(contractService.listContracts(filter)));
    }

    @GetMapping("/alerts")
    public ResponseEntity<ApiResponse<List<SupplierContractAlertResponse>>> getAlerts() {
        return ResponseEntity.ok(ApiResponse.ok(contractService.listAlerts()));
    }

    @GetMapping("/applicable")
    public ResponseEntity<ApiResponse<List<ApplicableContractResponse>>> listApplicable(
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) List<UUID> variantIds) {
        return ResponseEntity.ok(ApiResponse.ok(contractService.listApplicableContracts(supplierId, variantIds)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SupplierContractResponse>> getDetail(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(contractService.getDetail(id)));
    }

    @GetMapping("/{id}/usage")
    public ResponseEntity<ApiResponse<SupplierContractUsageResponse>> getUsage(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(contractService.getUsage(id)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SupplierContractResponse>> createDraft(
            @Valid @RequestBody CreateSupplierContractRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(contractService.createDraft(request), "Tạo hợp đồng nguyên tắc nháp thành công"));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SupplierContractResponse>> updateDraft(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSupplierContractRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                contractService.updateDraft(id, request), "Cập nhật hợp đồng nháp thành công"));
    }

    @PostMapping("/from-quotation/{quotationId}")
    public ResponseEntity<ApiResponse<SupplierContractResponse>> createFromQuotation(@PathVariable UUID quotationId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        contractService.createFromQuotation(quotationId),
                        "Đã tạo hợp đồng nháp từ báo giá"));
    }

    @PostMapping("/{id}/new-version")
    public ResponseEntity<ApiResponse<SupplierContractResponse>> createNewVersion(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        contractService.createNewVersion(id),
                        "Đã tạo phiên bản hợp đồng mới (DRAFT)"));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ApiResponse<SupplierContractResponse>> activate(
            @PathVariable UUID id,
            @RequestBody(required = false) SupplierContractActionRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                contractService.activate(id, request), "Đã kích hoạt hợp đồng nguyên tắc"));
    }

    @PostMapping("/{id}/archive")
    public ResponseEntity<ApiResponse<SupplierContractResponse>> archiveDraft(
            @PathVariable UUID id,
            @RequestBody(required = false) SupplierContractActionRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                contractService.archiveDraft(id, request), "Đã lưu trữ hợp đồng nháp"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteDraft(@PathVariable UUID id) {
        contractService.deleteDraft(id);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã xóa hợp đồng nháp"));
    }

    @PostMapping("/{id}/terminate")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ApiResponse<SupplierContractResponse>> terminate(
            @PathVariable UUID id,
            @RequestBody SupplierContractActionRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                contractService.terminate(id, request), "Đã chấm dứt hợp đồng nguyên tắc"));
    }

    @PostMapping("/{id}/amendments")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ApiResponse<SupplierContractAmendmentResponse>> createAmendment(
            @PathVariable UUID id,
            @Valid @RequestBody CreateContractAmendmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(contractService.createAmendment(id, request), "Đã lập phụ lục hợp đồng"));
    }

    @GetMapping("/{id}/amendments")
    public ResponseEntity<ApiResponse<List<SupplierContractAmendmentResponse>>> listAmendments(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(contractService.listAmendments(id)));
    }

    @PostMapping(value = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<SupplierContractResponse.ContractAttachmentResponse>> uploadAttachment(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "CONTRACT") ContractAttachmentKind kind,
            @RequestParam(required = false) UUID amendmentId,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        contractService.uploadAttachment(id, kind, amendmentId, file),
                        "Tải tệp hợp đồng thành công"));
    }

    @DeleteMapping("/{id}/attachments/{attachmentId}")
    public ResponseEntity<ApiResponse<Void>> deleteAttachment(
            @PathVariable UUID id,
            @PathVariable UUID attachmentId) {
        contractService.deleteAttachment(id, attachmentId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã xóa tệp đính kèm hợp đồng"));
    }

    @GetMapping("/{id}/attachments/{attachmentId}/download")
    public ResponseEntity<byte[]> downloadAttachment(
            @PathVariable UUID id,
            @PathVariable UUID attachmentId) {
        StorageUploadPolicy.StoredObject stored = contractService.downloadAttachment(id, attachmentId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(stored.contentType()));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(stored.fileName(), StandardCharsets.UTF_8)
                .build());
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setContentLength(stored.content().length);
        return new ResponseEntity<>(stored.content(), headers, HttpStatus.OK);
    }

    @GetMapping("/{id}/attachments/{attachmentId}/excel-preview")
    public ResponseEntity<ApiResponse<SupplierQuotationExcelPreviewResponse>> previewExcelAttachment(
            @PathVariable UUID id,
            @PathVariable UUID attachmentId) {
        return ResponseEntity.ok(ApiResponse.ok(contractService.previewExcelAttachment(id, attachmentId)));
    }
}
