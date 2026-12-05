package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.response.AccountingDocumentUploadResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Lưu trữ tệp chứng từ kế toán (bản scan Hóa đơn NCC, Biên bản thỏa thuận sai sót HĐĐT)
 * tải lên từ máy tính người dùng (PDF, PNG, JPG, WEBP <= 5MB).
 */
@Service
public class AccountingDocumentStorageService {

    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "application/pdf",
            "image/png",
            "image/jpeg",
            "image/jpg",
            "image/webp"
    );
    private static final String SAFE_KEY_REGEX =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(pdf|png|jpg|webp)";

    private final Path storageRoot;

    public AccountingDocumentStorageService(
            @Value("${aquasuite.finance.upload-dir:uploads/accounting-docs}") String uploadDir) {
        this.storageRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public AccountingDocumentUploadResponse store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Vui lòng chọn tệp chứng từ hợp lệ để tải lên.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new AppException(CommonErrorCode.MULTIPART_TOO_LARGE, "Dung lượng tệp vượt quá giới hạn tối đa 5MB.");
        }

        String extension = resolveValidatedExtension(file.getOriginalFilename(), file.getContentType());
        String canonicalMime = mimeForExtension(extension);
        String storedFileName = UUID.randomUUID() + extension;

        try {
            Files.createDirectories(storageRoot);
            Path target = resolveSafePath(storedFileName);
            Files.write(target, file.getBytes(), StandardOpenOption.CREATE_NEW);
            String safeOriginal = sanitizeOriginalFilename(file.getOriginalFilename(), storedFileName);
            return new AccountingDocumentUploadResponse(
                    storedFileName,
                    safeOriginal,
                    canonicalMime,
                    file.getSize(),
                    "/api/v1/finance/documents/" + storedFileName
            );
        } catch (IOException ex) {
            throw new AppException(CommonErrorCode.INTERNAL_SERVER_ERROR, "Không thể lưu tệp chứng từ lên máy chủ.");
        }
    }

    public StoredDocument read(String fileName) {
        Path file = resolveSafePath(fileName);
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                throw new AppException(CommonErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tệp chứng từ yêu cầu.");
            }
            String lower = fileName.toLowerCase(Locale.ROOT);
            String ext = lower.substring(lower.lastIndexOf('.'));
            return new StoredDocument(fileName, mimeForExtension(ext), Files.readAllBytes(file));
        } catch (IOException ex) {
            throw new AppException(CommonErrorCode.INTERNAL_SERVER_ERROR, "Không thể đọc tệp chứng từ đã lưu.");
        }
    }

    private Path resolveSafePath(String fileName) {
        if (fileName == null || !fileName.matches(SAFE_KEY_REGEX)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Tên tệp chứng từ không hợp lệ.");
        }
        Path resolved = storageRoot.resolve(fileName).normalize();
        if (!resolved.startsWith(storageRoot)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Đường dẫn tệp chứng từ không hợp lệ.");
        }
        return resolved;
    }

    private String resolveValidatedExtension(String originalFilename, String contentType) {
        String mime = contentType != null ? contentType.trim().toLowerCase(Locale.ROOT) : "";
        String lowerName = originalFilename != null ? originalFilename.trim().toLowerCase(Locale.ROOT) : "";

        if (!mime.isEmpty() && !ALLOWED_MIME_TYPES.contains(mime)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Chỉ hỗ trợ tải lên tệp PDF hoặc ảnh (PNG, JPG, WEBP).");
        }

        String ext = switch (mime) {
            case "application/pdf" -> ".pdf";
            case "image/png" -> ".png";
            case "image/jpeg", "image/jpg" -> ".jpg";
            case "image/webp" -> ".webp";
            default -> {
                if (lowerName.endsWith(".pdf")) yield ".pdf";
                if (lowerName.endsWith(".png")) yield ".png";
                if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) yield ".jpg";
                if (lowerName.endsWith(".webp")) yield ".webp";
                throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                        "Chỉ hỗ trợ tải lên tệp PDF hoặc ảnh (PNG, JPG, WEBP).");
            }
        };

        if (!lowerName.isEmpty() && lowerName.contains(".")) {
            String fileExt = lowerName.substring(lowerName.lastIndexOf('.'));
            boolean matches = (".pdf".equals(ext) && ".pdf".equals(fileExt))
                    || (".png".equals(ext) && ".png".equals(fileExt))
                    || (".jpg".equals(ext) && (".jpg".equals(fileExt) || ".jpeg".equals(fileExt)))
                    || (".webp".equals(ext) && ".webp".equals(fileExt));
            if (!matches) {
                throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                        "Định dạng phần mở rộng tệp không khớp với loại nội dung tải lên.");
            }
        }
        return ext;
    }

    private String mimeForExtension(String ext) {
        return switch (ext) {
            case ".pdf" -> "application/pdf";
            case ".png" -> "image/png";
            case ".jpg" -> "image/jpeg";
            case ".webp" -> "image/webp";
            default -> "application/octet-stream";
        };
    }

    private String sanitizeOriginalFilename(String originalFilename, String fallback) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return fallback;
        }
        String cleaned = Paths.get(originalFilename).getFileName().toString().replaceAll("[\\r\\n]", "").trim();
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    public record StoredDocument(String fileName, String contentType, byte[] bytes) {
    }
}
