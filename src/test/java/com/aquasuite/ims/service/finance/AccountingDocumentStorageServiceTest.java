package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.response.AccountingDocumentUploadResponse;
import com.aquasuite.ims.exception.AppException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountingDocumentStorageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void storeAndReadPdf_succeeds() {
        AccountingDocumentStorageService service = new AccountingDocumentStorageService(tempDir.toString());
        byte[] content = "%PDF-1.4 sample".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "bien-ban.pdf", "application/pdf", content);

        AccountingDocumentUploadResponse uploaded = service.store(file);
        assertThat(uploaded.fileName()).endsWith(".pdf");
        assertThat(uploaded.fileUrl()).isEqualTo("/api/v1/finance/documents/" + uploaded.fileName());
        assertThat(uploaded.contentType()).isEqualTo("application/pdf");

        AccountingDocumentStorageService.StoredDocument read = service.read(uploaded.fileName());
        assertThat(read.bytes()).isEqualTo(content);
        assertThat(read.contentType()).isEqualTo("application/pdf");
    }

    @Test
    void storeRejectsUnsupportedExtensionAndPathTraversal() {
        AccountingDocumentStorageService service = new AccountingDocumentStorageService(tempDir.toString());
        MockMultipartFile exe = new MockMultipartFile("file", "bad.exe", "application/octet-stream", new byte[]{1, 2});

        assertThatThrownBy(() -> service.store(exe)).isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.read("../secret.pdf")).isInstanceOf(AppException.class);
    }
}
