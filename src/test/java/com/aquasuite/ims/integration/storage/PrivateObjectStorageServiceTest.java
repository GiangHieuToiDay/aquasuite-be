package com.aquasuite.ims.integration.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PrivateObjectStorageServiceTest {

    private static final String BUCKET = "aquasuite-private";

    @Mock
    private MinioClient minioClient;

    private PrivateObjectStorageService storageService;

    @BeforeEach
    void setUp() {
        storageService = PrivateObjectStorageService.forTesting(minioClient, BUCKET);
    }

    @Test
    @DisplayName("Upload file PDF hợp lệ tạo objectKey an toàn và lưu đúng Content-Type phát hiện được")
    void uploadValidPdfWithMagicByteEnforcement() throws Exception {
        UUID quoteId = UUID.randomUUID();
        byte[] pdfBytes = "%PDF-1.7\nhello".getBytes(StandardCharsets.US_ASCII);
        // Dù client khai báo application/octet-stream, detector vẫn dùng magic bytes (%PDF-) -> application/pdf
        MockMultipartFile file = new MockMultipartFile("file", "bao\"gia\n01.pdf", "application/octet-stream", pdfBytes);
        when(minioClient.bucketExists(any(BucketExistsArgs.class))).thenReturn(false);

        StorageUploadPolicy policy = new StorageUploadPolicy(
                "supplier-quotations/" + quoteId,
                10L * 1024 * 1024,
                Set.of(ContentTypeMagicDetector.MIME_PDF, ContentTypeMagicDetector.MIME_PNG),
                true);

        StorageUploadPolicy.UploadResult result = storageService.upload(policy, file);

        assertThat(result.objectKey())
                .startsWith("supplier-quotations/" + quoteId + "/")
                .endsWith(".pdf");
        assertThat(result.mimeType()).isEqualTo(ContentTypeMagicDetector.MIME_PDF);
        assertThat(result.fileSize()).isEqualTo(pdfBytes.length);
        assertThat(result.sanitizedFileName()).isEqualTo("bao_gia_01.pdf");

        verify(minioClient).makeBucket(any(MakeBucketArgs.class));
        ArgumentCaptor<PutObjectArgs> putCaptor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minioClient).putObject(putCaptor.capture());
        assertThat(putCaptor.getValue().contentType()).isEqualTo(ContentTypeMagicDetector.MIME_PDF);
    }

    @Test
    @DisplayName("Chặn file vượt quá giới hạn dung lượng trước khi đụng MinIO")
    void rejectsOversizedFile() throws Exception {
        byte[] bytes = new byte[1025];
        MockMultipartFile file = new MockMultipartFile("file", "big.pdf", "application/pdf", bytes);
        StorageUploadPolicy policy = new StorageUploadPolicy(
                "supplier-quotations/test", 1024, Set.of(ContentTypeMagicDetector.MIME_PDF), true);

        assertThatThrownBy(() -> storageService.upload(policy, file))
                .isInstanceOf(StorageException.class)
                .extracting(e -> ((StorageException) e).getReason())
                .isEqualTo(StorageException.FailureReason.TOO_LARGE);

        verify(minioClient, never()).putObject(any(PutObjectArgs.class));
    }

    @Test
    @DisplayName("Read và Delete thao tác đúng bucket/object và chặn path traversal")
    void readAndDeleteWorkCleanly() throws Exception {
        String key = "supplier-quotations/123/doc.pdf";
        byte[] content = "%PDF-1.4\nbody".getBytes(StandardCharsets.US_ASCII);
        StatObjectResponse stat = mock(StatObjectResponse.class);
        when(stat.contentType()).thenReturn("application/pdf");
        when(minioClient.statObject(any(StatObjectArgs.class))).thenReturn(stat);

        GetObjectResponse stream = mock(GetObjectResponse.class);
        when(stream.readAllBytes()).thenReturn(content);
        when(minioClient.getObject(any(GetObjectArgs.class))).thenReturn(stream);

        StorageUploadPolicy.StoredObject stored = storageService.read(key);
        assertThat(stored.content()).isEqualTo(content);
        assertThat(stored.contentType()).isEqualTo("application/pdf");
        assertThat(stored.fileName()).isEqualTo("doc.pdf");

        storageService.delete(key);
        verify(minioClient).removeObject(any(RemoveObjectArgs.class));

        assertThatThrownBy(() -> storageService.read("supplier-quotations/../secret.pdf"))
                .isInstanceOf(StorageException.class)
                .extracting(e -> ((StorageException) e).getReason())
                .isEqualTo(StorageException.FailureReason.NOT_FOUND);
    }

    @Test
    @DisplayName("Fallback local lưu vào thư mục con logic trong uploads, đọc lại và xóa sạch sẽ")
    void localFallbackStoresReadsAndDeletesUnderLogicalSubfolders(@TempDir Path tempDir) {
        PrivateObjectStorageService localService = PrivateObjectStorageService.forLocalTesting(tempDir);
        UUID quoteId = UUID.randomUUID();
        byte[] pdfBytes = "%PDF-1.7\nlocal".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile("file", "bao-gia.pdf", "application/octet-stream", pdfBytes);

        StorageUploadPolicy policy = new StorageUploadPolicy(
                "supplier-quotations/" + quoteId,
                10L * 1024 * 1024,
                Set.of(ContentTypeMagicDetector.MIME_PDF),
                true);

        StorageUploadPolicy.UploadResult uploaded = localService.upload(policy, file);
        assertThat(uploaded.objectKey()).startsWith("supplier-quotations/" + quoteId + "/").endsWith(".pdf");

        Path savedFile = tempDir.resolve(uploaded.objectKey());
        assertThat(Files.isRegularFile(savedFile)).isTrue();

        localService.requireOwnedObject("supplier-quotations/" + quoteId, uploaded.objectKey());
        StorageUploadPolicy.StoredObject readBack = localService.read(uploaded.objectKey());
        assertThat(readBack.content()).isEqualTo(pdfBytes);
        assertThat(readBack.contentType()).isEqualTo(ContentTypeMagicDetector.MIME_PDF);

        localService.delete(uploaded.objectKey());
        assertThat(Files.exists(savedFile)).isFalse();
    }
}
