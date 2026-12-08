package com.aquasuite.ims.integration.storage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Kiểm tra định dạng tệp thực tế dựa trên magic bytes, cấu trúc ZIP an toàn (chống zip bomb cho .xlsx)
 * và đối chiếu chéo với phần mở rộng tệp (nếu có).
 */
public final class ContentTypeMagicDetector {

    public static final String MIME_PNG = "image/png";
    public static final String MIME_JPEG = "image/jpeg";
    public static final String MIME_WEBP = "image/webp";
    public static final String MIME_PDF = "application/pdf";
    public static final String MIME_XLS = "application/vnd.ms-excel";
    public static final String MIME_XLSX =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    public static final int MAX_ZIP_ENTRIES = 500;
    public static final long MAX_UNCOMPRESSED_BYTES = 30L * 1024 * 1024;

    private static final Map<String, Set<String>> MIME_TO_EXTENSIONS = Map.of(
            MIME_PNG, Set.of("png"),
            MIME_JPEG, Set.of("jpg", "jpeg"),
            MIME_WEBP, Set.of("webp"),
            MIME_PDF, Set.of("pdf"),
            MIME_XLS, Set.of("xls"),
            MIME_XLSX, Set.of("xlsx")
    );

    private static final Map<String, String> MIME_TO_DEFAULT_EXT = Map.of(
            MIME_PNG, ".png",
            MIME_JPEG, ".jpg",
            "image/jpg", ".jpg",
            MIME_WEBP, ".webp",
            MIME_PDF, ".pdf",
            MIME_XLS, ".xls",
            MIME_XLSX, ".xlsx"
    );

    private ContentTypeMagicDetector() {
    }

    public static String detectAndValidate(
            byte[] bytes,
            String originalFileName,
            Set<String> allowedMimeTypes) {
        if (bytes == null || bytes.length == 0) {
            throw new StorageException(StorageException.FailureReason.INVALID_FILE, "Tệp tải lên rỗng.");
        }

        String detectedMime = detectMime(bytes);
        if (detectedMime == null) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Không nhận diện được định dạng tệp hợp lệ từ nội dung nhị phân.");
        }

        if (allowedMimeTypes != null && !allowedMimeTypes.isEmpty()) {
            boolean allowed = allowedMimeTypes.stream()
                    .map(m -> m.toLowerCase(Locale.ROOT))
                    .anyMatch(detectedMime::equals);
            if (!allowed) {
                throw new StorageException(
                        StorageException.FailureReason.INVALID_FILE,
                        "Định dạng tệp không được phép: " + detectedMime);
            }
        }

        validateExtensionMatches(originalFileName, detectedMime);

        if (MIME_XLSX.equals(detectedMime)) {
            validateXlsxZipSafety(bytes);
        }

        return detectedMime;
    }

    public static String extensionForMime(String mimeType) {
        if (mimeType == null) {
            return "";
        }
        return MIME_TO_DEFAULT_EXT.getOrDefault(mimeType.toLowerCase(Locale.ROOT), "");
    }

    private static String detectMime(byte[] bytes) {
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return MIME_PNG;
        }
        // JPEG: FF D8 FF
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return MIME_JPEG;
        }
        // WEBP: RIFF....WEBP
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return MIME_WEBP;
        }
        // PDF: %PDF-
        if (bytes.length >= 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-') {
            return MIME_PDF;
        }
        // XLS (OLE2 Compound Binary): D0 CF 11 E0 A1 B1 1A E1
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0xD0
                && (bytes[1] & 0xFF) == 0xCF
                && (bytes[2] & 0xFF) == 0x11
                && (bytes[3] & 0xFF) == 0xE0
                && (bytes[4] & 0xFF) == 0xA1
                && (bytes[5] & 0xFF) == 0xB1
                && (bytes[6] & 0xFF) == 0x1A
                && (bytes[7] & 0xFF) == 0xE1) {
            return MIME_XLS;
        }
        // XLSX (OOXML ZIP container): PK\x03\x04
        if (bytes.length >= 4
                && bytes[0] == 0x50
                && bytes[1] == 0x4B
                && bytes[2] == 0x03
                && bytes[3] == 0x04) {
            return MIME_XLSX;
        }
        return null;
    }

    private static void validateExtensionMatches(String originalFileName, String detectedMime) {
        if (originalFileName == null || originalFileName.isBlank()) {
            return;
        }
        int dotIdx = originalFileName.lastIndexOf('.');
        if (dotIdx < 0 || dotIdx == originalFileName.length() - 1) {
            return;
        }
        String ext = originalFileName.substring(dotIdx + 1).toLowerCase(Locale.ROOT).trim();
        Set<String> validExtensions = MIME_TO_EXTENSIONS.getOrDefault(detectedMime, Set.of());
        if (!validExtensions.contains(ext)) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Phần mở rộng tệp (." + ext + ") không khớp với nội dung thực tế (" + detectedMime + ").");
        }
    }

    private static void validateXlsxZipSafety(byte[] bytes) {
        boolean hasContentTypes = false;
        boolean hasWorkbook = false;
        int entryCount = 0;
        long totalUncompressed = 0L;
        byte[] buffer = new byte[8192];

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw new StorageException(
                            StorageException.FailureReason.INVALID_FILE,
                            "Tệp Excel vượt quá số lượng entry cho phép (nghi ngờ zip bomb).");
                }
                String entryName = entry.getName();
                if (entryName != null && (entryName.contains("..") || entryName.startsWith("/") || entryName.startsWith("\\"))) {
                    throw new StorageException(
                            StorageException.FailureReason.INVALID_FILE,
                            "Đường dẫn entry trong tệp Excel không hợp lệ.");
                }
                if ("[Content_Types].xml".equals(entryName)) {
                    hasContentTypes = true;
                } else if ("xl/workbook.xml".equals(entryName)) {
                    hasWorkbook = true;
                }

                int read;
                while ((read = zis.read(buffer)) != -1) {
                    totalUncompressed += read;
                    if (totalUncompressed > MAX_UNCOMPRESSED_BYTES) {
                        throw new StorageException(
                                StorageException.FailureReason.TOO_LARGE,
                                "Dung lượng giải nén của tệp Excel vượt quá giới hạn 30MB.");
                    }
                }
                zis.closeEntry();
            }
        } catch (StorageException ex) {
            throw ex;
        } catch (IOException | IllegalArgumentException ex) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Tệp Excel (.xlsx) bị hỏng hoặc không đúng cấu trúc ZIP.");
        }

        if (!hasContentTypes || !hasWorkbook) {
            throw new StorageException(
                    StorageException.FailureReason.INVALID_FILE,
                    "Tệp ZIP không phải bảng tính Excel (.xlsx) hợp lệ.");
        }
    }
}
