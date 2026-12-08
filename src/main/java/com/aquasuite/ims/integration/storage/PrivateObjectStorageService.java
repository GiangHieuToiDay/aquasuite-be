package com.aquasuite.ims.integration.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Dịch vụ lưu trữ đối tượng private dùng chung cho chứng từ tín dụng CRM,
 * file đính kèm báo giá NCC và hợp đồng nguyên tắc.
 * Ưu tiên MinIO khi cấu hình đầy đủ; nếu bật local-fallback (dev/local) sẽ lưu
 * thẳng vào thư mục local (mặc định ./uploads) theo đúng cấu trúc thư mục con của objectKey.
 */
@Slf4j
@Service
public class PrivateObjectStorageService {

    @Value("${minio.endpoint:}")
    private String endpoint;

    @Value("${minio.access-key:}")
    private String accessKey;

    @Value("${minio.secret-key:}")
    private String secretKey;

    @Value("${minio.bucket:aquasuite-private}")
    private String bucket;

    @Value("${aquasuite.storage.local-fallback:false}")
    private boolean localFallback;

    @Value("${aquasuite.storage.local-directory:./uploads}")
    private String localDirectory = "./uploads";

    private MinioClient minioClientOverride;

    public PrivateObjectStorageService() {
    }

    public static PrivateObjectStorageService forTesting(MinioClient minioClient, String bucket) {
        PrivateObjectStorageService service = new PrivateObjectStorageService();
        service.minioClientOverride = minioClient;
        service.bucket = bucket;
        return service;
    }

    public static PrivateObjectStorageService forLocalTesting(Path localDirectory) {
        PrivateObjectStorageService service = new PrivateObjectStorageService();
        service.localFallback = true;
        service.localDirectory = localDirectory.toAbsolutePath().normalize().toString();
        return service;
    }

    public StorageUploadPolicy.UploadResult upload(StorageUploadPolicy policy, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new StorageException(StorageException.FailureReason.INVALID_FILE, "Tệp tải lên rỗng.");
        }
        if (file.getSize() > policy.maxFileSizeBytes()) {
            throw new StorageException(
                    StorageException.FailureReason.TOO_LARGE,
                    "Dung lượng tệp vượt quá giới hạn cho phép.");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (Exception ex) {
            throw new StorageException(StorageException.FailureReason.IO_ERROR, "Không thể đọc nội dung tệp tải lên.", ex);
        }

        if (content.length == 0) {
            throw new StorageException(StorageException.FailureReason.INVALID_FILE, "Tệp tải lên rỗng.");
        }
        if (content.length > policy.maxFileSizeBytes()) {
            throw new StorageException(
                    StorageException.FailureReason.TOO_LARGE,
                    "Dung lượng tệp vượt quá giới hạn cho phép.");
        }

        String resolvedMime = resolveMimeType(policy, file, content);
        String normalizedPrefix = policy.objectPrefix() == null ? "" : policy.objectPrefix().replaceAll("^/+|/+$", "");
        String ext = ContentTypeMagicDetector.extensionForMime(resolvedMime);
        String objectKey = (normalizedPrefix.isBlank() ? "" : normalizedPrefix + "/")
                + UUID.randomUUID() + ext;

        if (useLocalStorage()) {
            uploadLocal(objectKey, content);
            return new StorageUploadPolicy.UploadResult(
                    objectKey,
                    resolvedMime,
                    content.length,
                    sanitizeFileName(file.getOriginalFilename(), ext));
        }

        MinioClient client = client();

        try {
            ensureBucket(client);
            try (InputStream is = new ByteArrayInputStream(content)) {
                client.putObject(PutObjectArgs.builder()
                        .bucket(bucket)
                        .object(objectKey)
                        .stream(is, content.length, -1)
                        .contentType(resolvedMime)
                        .build());
            }
            return new StorageUploadPolicy.UploadResult(
                    objectKey,
                    resolvedMime,
                    content.length,
                    sanitizeFileName(file.getOriginalFilename(), ext));
        } catch (StorageException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("MinIO upload failed for object {}: {}", objectKey, ex.getMessage());
            throw new StorageException(StorageException.FailureReason.IO_ERROR, "Tải tệp lên kho lưu trữ thất bại.", ex);
        }
    }

    public void requireOwnedObject(String expectedPrefix, String objectKey) {
        String normalizedPrefix = expectedPrefix == null ? "" : expectedPrefix.replaceAll("^/+|/+$", "");
        if (objectKey == null || objectKey.isBlank() || objectKey.contains("..")
                || (!normalizedPrefix.isBlank() && !objectKey.startsWith(normalizedPrefix + "/"))) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Khóa đối tượng không hợp lệ hoặc không thuộc phạm vi cho phép.");
        }
        if (useLocalStorage()) {
            Path target = resolveLocalPath(objectKey, StorageException.FailureReason.INVALID_FILE);
            if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new StorageException(
                        StorageException.FailureReason.INVALID_FILE,
                        "Đối tượng không tồn tại trong kho lưu trữ.");
            }
            return;
        }
        try {
            client().statObject(StatObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (StorageException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Đối tượng không tồn tại trong kho lưu trữ.",
                    ex);
        }
    }

    public StorageUploadPolicy.StoredObject read(String objectKey) {
        if (objectKey == null || objectKey.isBlank() || objectKey.contains("..")) {
            throw new StorageException(StorageException.FailureReason.NOT_FOUND, "Không tìm thấy tệp.");
        }
        if (useLocalStorage()) {
            return readLocal(objectKey);
        }
        try {
            MinioClient client = client();
            StatObjectResponse stat = client.statObject(
                    StatObjectArgs.builder().bucket(bucket).object(objectKey).build());
            byte[] bytes;
            try (InputStream stream = client.getObject(
                    GetObjectArgs.builder().bucket(bucket).object(objectKey).build())) {
                bytes = stream.readAllBytes();
            }
            String contentType = (stat.contentType() != null && !stat.contentType().isBlank())
                    ? stat.contentType()
                    : "application/octet-stream";
            int slash = objectKey.lastIndexOf('/');
            String fileName = slash >= 0 ? objectKey.substring(slash + 1) : objectKey;
            return new StorageUploadPolicy.StoredObject(bytes, contentType, fileName);
        } catch (StorageException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new StorageException(StorageException.FailureReason.NOT_FOUND, "Không tìm thấy tệp trong kho lưu trữ.", ex);
        }
    }

    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank() || objectKey.contains("..")) {
            return;
        }
        if (useLocalStorage()) {
            try {
                Path target = resolveLocalPath(objectKey, StorageException.FailureReason.INVALID_FILE);
                Files.deleteIfExists(target);
            } catch (Exception ex) {
                log.warn("Failed to remove local object {}: {}", objectKey, ex.getMessage());
            }
            return;
        }
        try {
            client().removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (Exception ex) {
            log.warn("Failed to remove MinIO object {}: {}", objectKey, ex.getMessage());
        }
    }

    private String resolveMimeType(StorageUploadPolicy policy, MultipartFile file, byte[] content) {
        if (policy.enforceMagicBytes()) {
            return ContentTypeMagicDetector.detectAndValidate(
                    content, file.getOriginalFilename(), policy.allowedMimeTypes());
        }
        String declared = file.getContentType();
        if (declared == null || declared.isBlank()) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Thiếu loại nội dung (Content-Type) của tệp.");
        }
        String normalized = declared.toLowerCase(Locale.ROOT).trim();
        Set<String> allowed = policy.allowedMimeTypes();
        if (allowed != null && !allowed.isEmpty() && allowed.stream().noneMatch(m -> m.equalsIgnoreCase(normalized))) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Định dạng tệp không được hỗ trợ: " + normalized);
        }
        return normalized;
    }

    private MinioClient client() {
        if (minioClientOverride != null) {
            return minioClientOverride;
        }
        if (blank(endpoint) || blank(accessKey) || blank(secretKey)) {
            throw new StorageException(
                    StorageException.FailureReason.STORAGE_UNAVAILABLE,
                    "Kho lưu trữ MinIO chưa được cấu hình đầy đủ.");
        }
        return MinioClient.builder()
                .endpoint(endpoint.trim())
                .credentials(accessKey.trim(), secretKey.trim())
                .build();
    }

    private void ensureBucket(MinioClient client) throws Exception {
        if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
    }

    private static String sanitizeFileName(String originalFileName, String defaultExt) {
        if (originalFileName == null || originalFileName.isBlank()) {
            return "attachment" + defaultExt;
        }
        String base = originalFileName.replace("\\", "/");
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("[\\r\\n\"\\\\]", "_").trim();
        return base.isEmpty() ? ("attachment" + defaultExt) : base;
    }

    private boolean useLocalStorage() {
        return minioClientOverride == null
                && (blank(endpoint) || blank(accessKey) || blank(secretKey))
                && localFallback;
    }

    private void uploadLocal(String objectKey, byte[] content) {
        Path target = resolveLocalPath(objectKey, StorageException.FailureReason.INVALID_FILE);
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(target, content, StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) {
            log.warn("Local storage upload failed for object {}: {}", objectKey, ex.getMessage());
            throw new StorageException(StorageException.FailureReason.IO_ERROR, "Tải tệp lên thư mục lưu trữ thất bại.", ex);
        }
    }

    private StorageUploadPolicy.StoredObject readLocal(String objectKey) {
        Path target = resolveLocalPath(objectKey, StorageException.FailureReason.NOT_FOUND);
        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new StorageException(StorageException.FailureReason.NOT_FOUND, "Không tìm thấy tệp trong kho lưu trữ.");
        }
        try {
            byte[] bytes = Files.readAllBytes(target);
            String contentType = detectContentTypeFromPath(target);
            return new StorageUploadPolicy.StoredObject(bytes, contentType, target.getFileName().toString());
        } catch (IOException ex) {
            throw new StorageException(StorageException.FailureReason.NOT_FOUND, "Không thể đọc tệp trong kho lưu trữ.", ex);
        }
    }

    private Path resolveLocalPath(String objectKey, StorageException.FailureReason invalidReason) {
        if (blank(localDirectory)) {
            throw new StorageException(
                    StorageException.FailureReason.STORAGE_UNAVAILABLE,
                    "Thư mục lưu trữ local chưa được cấu hình.");
        }
        if (objectKey == null || objectKey.isBlank() || objectKey.contains("..")
                || objectKey.startsWith("/") || objectKey.startsWith("\\")) {
            throw new StorageException(invalidReason, "Khóa đối tượng không hợp lệ.");
        }
        String cleanKey = objectKey.replace("\\", "/");
        Path root = Path.of(localDirectory).toAbsolutePath().normalize();
        Path target = root.resolve(cleanKey).normalize();
        if (!target.startsWith(root)) {
            throw new StorageException(invalidReason, "Khóa đối tượng không hợp lệ.");
        }
        return target;
    }

    private static String detectContentTypeFromPath(Path target) throws IOException {
        String name = target.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) return ContentTypeMagicDetector.MIME_PNG;
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return ContentTypeMagicDetector.MIME_JPEG;
        if (name.endsWith(".webp")) return ContentTypeMagicDetector.MIME_WEBP;
        if (name.endsWith(".pdf")) return ContentTypeMagicDetector.MIME_PDF;
        if (name.endsWith(".xls")) return ContentTypeMagicDetector.MIME_XLS;
        if (name.endsWith(".xlsx")) return ContentTypeMagicDetector.MIME_XLSX;
        String probed = Files.probeContentType(target);
        return (probed != null && !probed.isBlank()) ? probed : "application/octet-stream";
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
