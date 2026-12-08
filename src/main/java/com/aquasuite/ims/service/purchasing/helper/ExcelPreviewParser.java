package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationExcelPreviewResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.integration.storage.ContentTypeMagicDetector;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Chuyển đổi file Excel (.xls / .xlsx) sang dữ liệu bảng an toàn để hiển thị đối chiếu trên FE.
 */
public final class ExcelPreviewParser {

    static final int MAX_SHEETS = 10;
    static final int MAX_ROWS = 200;
    static final int MAX_COLUMNS = 30;

    private ExcelPreviewParser() {
    }

    public static boolean isExcelAttachment(String mimeType, String fileName) {
        String mime = mimeType == null ? "" : mimeType.toLowerCase(Locale.ROOT);
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        return ContentTypeMagicDetector.MIME_XLS.equals(mime)
                || ContentTypeMagicDetector.MIME_XLSX.equals(mime)
                || name.endsWith(".xls")
                || name.endsWith(".xlsx");
    }

    public static SupplierQuotationExcelPreviewResponse parse(
            byte[] content,
            UUID attachmentId,
            String fileName) {
        if (content == null || content.length == 0) {
            throw new AppException(PurchasingErrorCode.SQ_INVALID_ATTACHMENT);
        }

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            DataFormatter formatter = new DataFormatter(Locale.forLanguageTag("vi-VN"));
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            int sheetCount = Math.min(workbook.getNumberOfSheets(), MAX_SHEETS);
            List<SupplierQuotationExcelPreviewResponse.SheetPreview> sheets = new ArrayList<>(sheetCount);

            for (int s = 0; s < sheetCount; s++) {
                Sheet sheet = workbook.getSheetAt(s);
                sheets.add(parseSheet(sheet, formatter, evaluator));
            }

            return SupplierQuotationExcelPreviewResponse.builder()
                    .attachmentId(attachmentId)
                    .fileName(fileName)
                    .sheets(sheets)
                    .build();
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AppException(PurchasingErrorCode.SQ_INVALID_ATTACHMENT);
        }
    }

    private static SupplierQuotationExcelPreviewResponse.SheetPreview parseSheet(
            Sheet sheet,
            DataFormatter formatter,
            FormulaEvaluator evaluator) {
        int physicalLastRow = sheet.getLastRowNum();
        int rowLimit = Math.min(physicalLastRow + 1, MAX_ROWS);
        boolean truncated = physicalLastRow + 1 > MAX_ROWS;

        List<List<String>> rows = new ArrayList<>();
        int maxCols = 0;

        for (int r = 0; r < rowLimit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                rows.add(List.of());
                continue;
            }
            int lastCell = row.getLastCellNum();
            if (lastCell <= 0) {
                rows.add(List.of());
                continue;
            }
            if (lastCell > MAX_COLUMNS) {
                truncated = true;
            }
            int colLimit = Math.min(lastCell, MAX_COLUMNS);
            List<String> cells = new ArrayList<>(colLimit);
            int nonBlankEnd = 0;
            for (int c = 0; c < colLimit; c++) {
                Cell cell = row.getCell(c);
                String val = cell == null ? "" : formatter.formatCellValue(cell, evaluator).trim();
                cells.add(val);
                if (!val.isEmpty()) {
                    nonBlankEnd = c + 1;
                }
            }
            List<String> trimmedRow = nonBlankEnd == 0 ? List.of() : new ArrayList<>(cells.subList(0, nonBlankEnd));
            maxCols = Math.max(maxCols, trimmedRow.size());
            rows.add(trimmedRow);
        }

        while (!rows.isEmpty() && rows.get(rows.size() - 1).isEmpty()) {
            rows.remove(rows.size() - 1);
        }

        return SupplierQuotationExcelPreviewResponse.SheetPreview.builder()
                .name(sheet.getSheetName())
                .rows(rows)
                .totalRows(Math.max(0, physicalLastRow + 1))
                .totalColumns(maxCols)
                .truncated(truncated)
                .build();
    }
}
