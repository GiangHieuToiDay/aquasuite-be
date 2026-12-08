package com.aquasuite.ims.integration.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentTypeMagicDetectorTest {

    private static final Set<String> QUOTATION_ALLOWED = Set.of(
            ContentTypeMagicDetector.MIME_PNG,
            ContentTypeMagicDetector.MIME_JPEG,
            ContentTypeMagicDetector.MIME_WEBP,
            ContentTypeMagicDetector.MIME_PDF,
            ContentTypeMagicDetector.MIME_XLS,
            ContentTypeMagicDetector.MIME_XLSX
    );

    @Test
    @DisplayName("Nhận diện chính xác magic bytes PNG, JPEG, WEBP, PDF, XLS, XLSX")
    void detectsValidSignatures() throws IOException {
        byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
        byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16};
        byte[] webp = new byte[] {'R', 'I', 'F', 'F', 1, 0, 0, 0, 'W', 'E', 'B', 'P', 0};
        byte[] pdf = "%PDF-1.7\n1 0 obj".getBytes(StandardCharsets.US_ASCII);
        byte[] xls = new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
        byte[] xlsx = buildMinimalXlsx();

        assertThat(ContentTypeMagicDetector.detectAndValidate(png, "quote.png", QUOTATION_ALLOWED))
                .isEqualTo(ContentTypeMagicDetector.MIME_PNG);
        assertThat(ContentTypeMagicDetector.detectAndValidate(jpeg, "quote.jpeg", QUOTATION_ALLOWED))
                .isEqualTo(ContentTypeMagicDetector.MIME_JPEG);
        assertThat(ContentTypeMagicDetector.detectAndValidate(webp, "quote.webp", QUOTATION_ALLOWED))
                .isEqualTo(ContentTypeMagicDetector.MIME_WEBP);
        assertThat(ContentTypeMagicDetector.detectAndValidate(pdf, "quote.pdf", QUOTATION_ALLOWED))
                .isEqualTo(ContentTypeMagicDetector.MIME_PDF);
        assertThat(ContentTypeMagicDetector.detectAndValidate(xls, "quote.xls", QUOTATION_ALLOWED))
                .isEqualTo(ContentTypeMagicDetector.MIME_XLS);
        assertThat(ContentTypeMagicDetector.detectAndValidate(xlsx, "quote.xlsx", QUOTATION_ALLOWED))
                .isEqualTo(ContentTypeMagicDetector.MIME_XLSX);
    }

    @Test
    @DisplayName("Từ chối file đổi đuôi giả mạo (.exe/.html đổi đuôi thành .pdf/.xlsx)")
    void rejectsSpoofedExtensionOrHtmlDisguisedAsPdfOrXlsx() throws IOException {
        byte[] htmlPayload = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> ContentTypeMagicDetector.detectAndValidate(htmlPayload, "quote.pdf", QUOTATION_ALLOWED))
                .isInstanceOf(StorageException.class)
                .extracting(e -> ((StorageException) e).getReason())
                .isEqualTo(StorageException.FailureReason.INVALID_FILE);

        // PNG thật nhưng cố tình đặt tên .pdf
        byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        assertThatThrownBy(() -> ContentTypeMagicDetector.detectAndValidate(pngBytes, "fake.pdf", QUOTATION_ALLOWED))
                .isInstanceOf(StorageException.class)
                .extracting(e -> ((StorageException) e).getReason())
                .isEqualTo(StorageException.FailureReason.INVALID_FILE);

        // ZIP thường không có xl/workbook.xml đặt tên .xlsx
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zos.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("word/document.xml"));
            zos.write("<w/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertThatThrownBy(() -> ContentTypeMagicDetector.detectAndValidate(baos.toByteArray(), "docx_as.xlsx", QUOTATION_ALLOWED))
                .isInstanceOf(StorageException.class);
    }

    @Test
    @DisplayName("Chống Zip Bomb: từ chối .xlsx có > 500 entry hoặc giải nén > 30MB")
    void blocksZipBombByEntryCountAndDecompressedSize() throws IOException {
        // 1) Entry count > 500
        ByteArrayOutputStream tooManyEntries = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(tooManyEntries)) {
            zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zos.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("xl/workbook.xml"));
            zos.write("<workbook/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            for (int i = 0; i < 502; i++) {
                zos.putNextEntry(new ZipEntry("xl/worksheets/sheet" + i + ".xml"));
                zos.write("<s/>".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        assertThatThrownBy(() -> ContentTypeMagicDetector.detectAndValidate(
                tooManyEntries.toByteArray(), "bomb-entries.xlsx", QUOTATION_ALLOWED))
                .isInstanceOf(StorageException.class)
                .extracting(e -> ((StorageException) e).getReason())
                .isEqualTo(StorageException.FailureReason.INVALID_FILE);

        // 2) Decompressed bytes > 30MB (dữ liệu nén zeros nén rất nhỏ nhưng bung ra > 30MB)
        ByteArrayOutputStream oversizedUncompressed = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(oversizedUncompressed)) {
            zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zos.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("xl/workbook.xml"));
            zos.write("<workbook/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("xl/worksheets/big.xml"));
            byte[] chunk = new byte[1024 * 1024]; // 1MB zeros
            for (int i = 0; i < 31; i++) {
                zos.write(chunk);
            }
            zos.closeEntry();
        }
        assertThat(oversizedUncompressed.size()).isLessThan(1024 * 1024); // Compressed size tiny!
        assertThatThrownBy(() -> ContentTypeMagicDetector.detectAndValidate(
                oversizedUncompressed.toByteArray(), "bomb-size.xlsx", QUOTATION_ALLOWED))
                .isInstanceOf(StorageException.class)
                .extracting(e -> ((StorageException) e).getReason())
                .isEqualTo(StorageException.FailureReason.TOO_LARGE);
    }

    private byte[] buildMinimalXlsx() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zos.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("xl/workbook.xml"));
            zos.write("<workbook/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }
}
