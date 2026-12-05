package com.aquasuite.ims.dto.finance.response;

public record AccountingDocumentUploadResponse(
        String fileName,
        String originalFileName,
        String contentType,
        long sizeBytes,
        String fileUrl
) {
}
