package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.common.ApiResponse;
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
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import com.aquasuite.ims.service.purchasing.SupplierQuotationService;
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
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/api/v1/purchasing/supplier-quotations")
@PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
@RequiredArgsConstructor
public class SupplierQuotationController {

    private final SupplierQuotationService quotationService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<SupplierQuotationListItemResponse>>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID rfqId,
            @RequestParam(required = false) SupplierQuotationStatus status,
            @RequestParam(required = false) Boolean expiredOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        SupplierQuotationFilterRequest filter = SupplierQuotationFilterRequest.builder()
                .search(search)
                .supplierId(supplierId)
                .rfqId(rfqId)
                .status(status)
                .expiredOnly(expiredOnly)
                .page(page)
                .size(size)
                .build();
        return ResponseEntity.ok(ApiResponse.ok(quotationService.listQuotations(filter)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> getDetail(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(quotationService.getDetail(id)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> createDraft(
            @Valid @RequestBody CreateSupplierQuotationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(quotationService.createDraft(request), "Tạo báo giá NCC thành công"));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> updateDraft(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSupplierQuotationRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                quotationService.updateDraft(id, request), "Cập nhật báo giá NCC thành công"));
    }

    @PostMapping(value = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<SupplierQuotationResponse.SupplierQuotationAttachmentResponse>> uploadAttachment(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(quotationService.uploadAttachment(id, file), "Tải tệp đính kèm thành công"));
    }

    @DeleteMapping("/{id}/attachments/{attachmentId}")
    public ResponseEntity<ApiResponse<Void>> deleteAttachment(
            @PathVariable UUID id,
            @PathVariable UUID attachmentId) {
        quotationService.deleteAttachment(id, attachmentId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã xóa tệp đính kèm"));
    }

    @GetMapping("/{id}/attachments/{attachmentId}/download")
    public ResponseEntity<byte[]> downloadAttachment(
            @PathVariable UUID id,
            @PathVariable UUID attachmentId) {
        StorageUploadPolicy.StoredObject stored = quotationService.downloadAttachment(id, attachmentId);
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
        return ResponseEntity.ok(ApiResponse.ok(quotationService.previewExcelAttachment(id, attachmentId)));
    }

    @PostMapping("/{id}/verify-activate")
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> verifyAndActivate(
            @PathVariable UUID id,
            @RequestBody(required = false) SupplierQuotationActionRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                quotationService.verifyAndActivate(id, request), "Đã đối chiếu và kích hoạt báo giá"));
    }

    @PostMapping("/{id}/accept")
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> accept(
            @PathVariable UUID id,
            @RequestBody(required = false) SupplierQuotationActionRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                quotationService.acceptQuotation(id, request), "Đã chốt chọn báo giá NCC"));
    }

    @PostMapping("/{id}/archive")
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> archive(
            @PathVariable UUID id,
            @RequestBody(required = false) SupplierQuotationActionRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                quotationService.archiveQuotation(id, request), "Đã lưu trữ báo giá NCC"));
    }

    @PostMapping("/{id}/clone")
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> cloneQuotation(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(quotationService.cloneQuotation(id), "Đã nhân bản báo giá sang bản nháp mới"));
    }

    @PatchMapping("/{id}/items/{itemId}/map-variant")
    public ResponseEntity<ApiResponse<SupplierQuotationResponse>> mapItemVariant(
            @PathVariable UUID id,
            @PathVariable UUID itemId,
            @Valid @RequestBody MapSupplierQuotationVariantRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                quotationService.mapItemVariant(id, itemId, request), "Đã liên kết SKU nội bộ cho dòng báo giá"));
    }

    @GetMapping("/variant-mappings")
    public ResponseEntity<ApiResponse<List<SupplierVariantMappingResponse>>> listVariantMappings(
            @RequestParam UUID supplierId) {
        return ResponseEntity.ok(ApiResponse.ok(quotationService.listVariantMappings(supplierId)));
    }
}
