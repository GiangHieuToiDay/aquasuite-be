package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationExcelPreviewResponse;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ExcelPreviewParserTest {

    @Test
    void parseXlsxExtractsSheetsRowsAndFormulas() throws Exception {
        byte[] xlsxBytes;
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Bao gia TOTO");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Ma hang");
            header.createCell(1).setCellValue("Ten SP");
            header.createCell(2).setCellValue("Don gia");

            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("CS886B");
            r1.createCell(1).setCellValue("Bon cau thong minh");
            r1.createCell(2).setCellValue(15000000);

            wb.write(out);
            xlsxBytes = out.toByteArray();
        }

        UUID attId = UUID.randomUUID();
        SupplierQuotationExcelPreviewResponse preview = ExcelPreviewParser.parse(xlsxBytes, attId, "bao-gia.xlsx");

        assertThat(preview.getAttachmentId()).isEqualTo(attId);
        assertThat(preview.getFileName()).isEqualTo("bao-gia.xlsx");
        assertThat(preview.getSheets()).hasSize(1);
        SupplierQuotationExcelPreviewResponse.SheetPreview s0 = preview.getSheets().get(0);
        assertThat(s0.getName()).isEqualTo("Bao gia TOTO");
        assertThat(s0.getTotalRows()).isEqualTo(2);
        assertThat(s0.getTotalColumns()).isEqualTo(3);
        assertThat(s0.isTruncated()).isFalse();
        assertThat(s0.getRows().get(0)).containsExactly("Ma hang", "Ten SP", "Don gia");
        assertThat(s0.getRows().get(1)).containsExactly("CS886B", "Bon cau thong minh", "15000000");
    }
}
