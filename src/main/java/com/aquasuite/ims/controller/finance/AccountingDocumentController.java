package com.aquasuite.ims.controller.finance;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.finance.response.AccountingDocumentUploadResponse;
import com.aquasuite.ims.service.finance.AccountingDocumentStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/finance/documents")
@RequiredArgsConstructor
public class AccountingDocumentController {

    private final AccountingDocumentStorageService storageService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER')")
    public ApiResponse<AccountingDocumentUploadResponse> upload(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(storageService.store(file), "Tải lên tệp chứng từ thành công.");
    }

    @GetMapping("/{fileName}")
    @PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER', 'SALES_STAFF')")
    public ResponseEntity<byte[]> read(@PathVariable String fileName) {
        AccountingDocumentStorageService.StoredDocument doc = storageService.read(fileName);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + doc.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(doc.bytes());
    }
}
