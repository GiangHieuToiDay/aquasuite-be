package com.aquasuite.ims.service.dashboard.export;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Helper dùng chung cho các báo cáo xuất Excel (.xlsx) dưới thương hiệu AquaSuite — Thám Vân Home.
 * Hỗ trợ định dạng tiền tệ VND, số lượng, phần trăm và chống Excel formula injection.
 */
public final class ReportExcelSupport {
    public static final String BRAND_HEADER = "AQUASUITE — THÁM VÂN HOME";
    public static final String BRAND_SUBTITLE = "Hệ thống quản lý cửa hàng thiết bị vệ sinh";
    public static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(VIETNAM_ZONE);

    private static final int MIN_COL_WIDTH = 3400;
    private static final int MAX_COL_WIDTH = 14000;

    private ReportExcelSupport() {}

    public static Styles createStyles(XSSFWorkbook workbook) {
        DataFormat format = workbook.createDataFormat();

        Font brandFont = workbook.createFont();
        brandFont.setBold(true);
        brandFont.setFontHeightInPoints((short) 14);
        brandFont.setColor(IndexedColors.DARK_BLUE.getIndex());
        CellStyle brand = workbook.createCellStyle();
        brand.setFont(brandFont);

        Font titleFont = workbook.createFont();
        titleFont.setBold(true);
        titleFont.setFontHeightInPoints((short) 12);
        CellStyle title = workbook.createCellStyle();
        title.setFont(titleFont);

        Font metaFont = workbook.createFont();
        metaFont.setItalic(true);
        metaFont.setFontHeightInPoints((short) 10);
        metaFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
        CellStyle meta = workbook.createCellStyle();
        meta.setFont(metaFont);

        Font sectionFont = workbook.createFont();
        sectionFont.setBold(true);
        sectionFont.setFontHeightInPoints((short) 11);
        sectionFont.setColor(IndexedColors.DARK_BLUE.getIndex());
        CellStyle section = workbook.createCellStyle();
        section.setFont(sectionFont);

        Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        CellStyle header = bordered(workbook);
        header.setFont(headerFont);
        header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        header.setAlignment(HorizontalAlignment.CENTER);
        header.setVerticalAlignment(VerticalAlignment.CENTER);
        header.setWrapText(true);

        CellStyle text = bordered(workbook);
        text.setAlignment(HorizontalAlignment.LEFT);

        CellStyle textCenter = bordered(workbook);
        textCenter.setAlignment(HorizontalAlignment.CENTER);

        Font boldFont = workbook.createFont();
        boldFont.setBold(true);
        CellStyle textBold = bordered(workbook);
        textBold.setFont(boldFont);
        textBold.setAlignment(HorizontalAlignment.LEFT);

        CellStyle integer = bordered(workbook);
        integer.setAlignment(HorizontalAlignment.RIGHT);
        integer.setDataFormat(format.getFormat("#,##0"));

        CellStyle decimal = bordered(workbook);
        decimal.setAlignment(HorizontalAlignment.RIGHT);
        decimal.setDataFormat(format.getFormat("#,##0.##"));

        CellStyle money = bordered(workbook);
        money.setAlignment(HorizontalAlignment.RIGHT);
        money.setDataFormat(format.getFormat("#,##0"));

        CellStyle moneyBold = bordered(workbook);
        moneyBold.setFont(boldFont);
        moneyBold.setAlignment(HorizontalAlignment.RIGHT);
        moneyBold.setDataFormat(format.getFormat("#,##0"));

        CellStyle percent = bordered(workbook);
        percent.setAlignment(HorizontalAlignment.RIGHT);
        percent.setDataFormat(format.getFormat("0.00\"%\""));

        return new Styles(brand, title, meta, section, header, text, textCenter, textBold,
                integer, decimal, money, moneyBold, percent);
    }

    public static int writeReportHeader(
            Sheet sheet, Styles styles, String reportTitle, List<String> metaLines, int mergeCols) {
        int rowIdx = 0;
        Row brandRow = sheet.createRow(rowIdx++);
        Cell brandCell = brandRow.createCell(0);
        brandCell.setCellValue(BRAND_HEADER);
        brandCell.setCellStyle(styles.brand());
        mergeIfNeeded(sheet, brandRow.getRowNum(), mergeCols);

        Row titleRow = sheet.createRow(rowIdx++);
        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue(reportTitle);
        titleCell.setCellStyle(styles.title());
        mergeIfNeeded(sheet, titleRow.getRowNum(), mergeCols);

        for (String line : metaLines) {
            Row metaRow = sheet.createRow(rowIdx++);
            Cell metaCell = metaRow.createCell(0);
            metaCell.setCellValue(sanitizeText(line));
            metaCell.setCellStyle(styles.meta());
            mergeIfNeeded(sheet, metaRow.getRowNum(), mergeCols);
        }
        return rowIdx + 1;
    }

    public static int writeSectionTitle(Sheet sheet, int rowIdx, Styles styles, String title, int mergeCols) {
        Row row = sheet.createRow(rowIdx);
        Cell cell = row.createCell(0);
        cell.setCellValue(title);
        cell.setCellStyle(styles.section());
        mergeIfNeeded(sheet, rowIdx, mergeCols);
        return rowIdx + 1;
    }

    public static int writeTableHeader(Sheet sheet, int rowIdx, Styles styles, List<String> headers) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(24);
        for (int i = 0; i < headers.size(); i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(headers.get(i));
            cell.setCellStyle(styles.header());
        }
        return rowIdx + 1;
    }

    public static void setText(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(sanitizeText(value == null || value.isBlank() ? "—" : value));
        cell.setCellStyle(style);
    }

    public static void setLong(Row row, int col, long value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    public static void setNumber(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value.doubleValue() : 0.0);
        cell.setCellStyle(style);
    }

    public static void setNullableNumber(Row row, int col, BigDecimal value, CellStyle numberStyle, CellStyle emptyStyle) {
        if (value == null) {
            setText(row, col, "—", emptyStyle);
            return;
        }
        setNumber(row, col, value, numberStyle);
    }

    public static void autoSizeColumns(Sheet sheet, int columnCount) {
        for (int i = 0; i < columnCount; i++) {
            sheet.autoSizeColumn(i);
            int width = sheet.getColumnWidth(i) + 900;
            sheet.setColumnWidth(i, Math.max(MIN_COL_WIDTH, Math.min(width, MAX_COL_WIDTH)));
        }
    }

    /** Ngăn Excel diễn giải chuỗi do người dùng nhập bắt đầu bằng ký tự công thức (=, +, -, @). */
    public static String sanitizeText(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@') {
            return "'" + value;
        }
        return value;
    }

    public static String formatDate(LocalDate date) {
        return date == null ? "—" : DATE_FORMAT.format(date);
    }

    public static String formatDateTime(OffsetDateTime time) {
        return time == null ? "—" : DATE_TIME_FORMAT.format(time);
    }

    private static void mergeIfNeeded(Sheet sheet, int rowIdx, int mergeCols) {
        if (mergeCols > 1) {
            sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, mergeCols - 1));
        }
    }

    private static CellStyle bordered(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setTopBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setLeftBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setRightBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    public record Styles(
            CellStyle brand,
            CellStyle title,
            CellStyle meta,
            CellStyle section,
            CellStyle header,
            CellStyle text,
            CellStyle textCenter,
            CellStyle textBold,
            CellStyle integer,
            CellStyle decimal,
            CellStyle money,
            CellStyle moneyBold,
            CellStyle percent) {}
}
