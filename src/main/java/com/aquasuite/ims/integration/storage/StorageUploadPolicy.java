package com.aquasuite.ims.integration.storage;

import java.util.Set;

public record StorageUploadPolicy(
        String objectPrefix,
        long maxFileSizeBytes,
        Set<String> allowedMimeTypes,
        boolean enforceMagicBytes
) {
    public record UploadResult(String objectKey, String mimeType, long fileSize, String sanitizedFileName) {
    }

    public record StoredObject(byte[] content, String contentType, String fileName) {
    }
}
