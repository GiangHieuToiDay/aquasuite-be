package com.aquasuite.ims.service.dashboard.export;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.BrandValuation;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.CategoryValuation;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.Summary;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.ValuationItem;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse.WarehouseValuation;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Kết xuất Báo cáo Định giá Tồn kho sang Excel (.xlsx — toàn bộ SKU khớp bộ lọc)
 * hoặc PDF (.pdf — A4 ngang, hiển thị Top 50 SKU có giá trị cao nhất).
 */
@Component
public class InventoryValuationReportExporter {
    public static final int PDF_TOP_SKU_LIMIT = 50;
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    public ExportedReportFile export(InventoryValuationReportResponse report, ReportExportFormat format) {
        String datePart = FILE_DATE.format(report.generatedAt().toLocalDate());
        String fileName = "bao-cao-dinh-gia-ton-kho-" + datePart + "." + format.extension();
        byte[] bytes = format == ReportExportFormat.PDF ? generatePdf(report) : generateExcel(report);
        return new ExportedReportFile(fileName, format.contentType(), bytes);
    }

    private byte[] generateExcel(InventoryValuationReportResponse report) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ReportExcelSupport.Styles styles = ReportExcelSupport.createStyles(workbook);
            buildOverviewSheet(workbook, styles, report);
            buildDetailSheet(workbook, styles, report);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể kết xuất file Excel báo cáo định giá tồn kho.", exception);
        }
    }

    private void buildOverviewSheet(
            XSSFWorkbook workbook, ReportExcelSupport.Styles styles, InventoryValuationReportResponse report) {
        Sheet sheet = workbook.createSheet("Tong_quan");
        List<String> meta = List.of(
                "Thời điểm chốt số liệu: " + ReportExcelSupport.formatDateTime(report.generatedAt()),
                "Cơ sở giá vốn: " + report.filters().costBasis()
                        + " | Kho: " + defaultAll(report.filters().warehouseCode())
                        + " | Trạng thái: " + (report.filters().stockStatus() == null ? "Tất cả" : report.filters().stockStatus())
                        + " | Ngưỡng tồn chậm: " + report.filters().slowMovingDays() + " ngày");

        int r = ReportExcelSupport.writeReportHeader(sheet, styles, "BÁO CÁO ĐỊNH GIÁ TỒN KHO", meta, 6);
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "1. TỔNG HỢP GIÁ TRỊ TỒN KHO & CẢNH BÁO", 6);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles, List.of("Chỉ tiêu", "Giá trị", "Ghi chú"));

        Summary s = report.summary();
        r = writeMoneyLine(sheet, r, styles, "Tổng giá trị tồn kho (theo giá vốn)", s.totalOnHandCostValue(), true,
                "Tổng SL vật lý: " + s.totalOnHandQty());
        r = writeMoneyLine(sheet, r, styles, "Giá trị hàng đang giữ cho đơn (reserved)", s.totalReservedCostValue(), false,
                "SL đang giữ: " + s.totalReservedQty());
        r = writeMoneyLine(sheet, r, styles, "Giá trị tồn khả dụng bán mới (available)", s.totalAvailableCostValue(), false,
                "SL khả dụng: " + s.totalAvailableQty());
        r = writeMoneyLine(sheet, r, styles, "Tổng giá trị bán lẻ dự kiến", s.totalRetailValue(), false, "VNĐ");
        r = writeMoneyLine(sheet, r, styles, "Lãi gộp tiềm năng", s.potentialGrossProfit(), true,
                "Biên lãi gộp dự kiến: " + s.potentialGrossMarginPercent() + "%");
        r = writeMoneyLine(sheet, r, styles, "Giá trị hàng tồn chậm luân chuyển", s.slowMovingCostValue(), false,
                s.slowMovingSkuCount() + " SKU không xuất >= " + report.filters().slowMovingDays() + " ngày");
        r = writeMoneyLine(sheet, r, styles, "Giá trị tồn của SKU ngừng kinh doanh (INACTIVE)", s.inactiveVariantCostValue(), false, "VNĐ");
        r = writeCountLine(sheet, r, styles, "Tổng số dòng SKU (Còn hàng / Tồn thấp / Hết hàng)", s.totalSkuCount(),
                s.inStockSkuCount() + " / " + s.lowStockSkuCount() + " / " + s.outOfStockSkuCount());
        r = writeCountLine(sheet, r, styles, "Cảnh báo SKU còn tồn nhưng thiếu giá vốn (= 0)", s.unvaluedSkuCount(),
                "Thiếu giá bán: " + s.missingSellingPriceSkuCount() + " SKU");

        r++;
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "2. PHÂN BỔ THEO KHO", 6);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Mã kho", "Số SKU", "Tổng SL tồn", "Giá trị vốn (VNĐ)", "Giá trị bán lẻ (VNĐ)", "Tỷ trọng vốn (%)"));
        for (WarehouseValuation w : report.byWarehouse()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, w.warehouseCode(), styles.textCenter());
            ReportExcelSupport.setLong(row, 1, w.skuCount(), styles.integer());
            ReportExcelSupport.setNumber(row, 2, w.onHandQty(), styles.decimal());
            ReportExcelSupport.setNumber(row, 3, w.onHandCostValue(), styles.money());
            ReportExcelSupport.setNumber(row, 4, w.retailValue(), styles.money());
            ReportExcelSupport.setNumber(row, 5, w.sharePercent(), styles.percent());
        }

        r++;
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "3. PHÂN BỔ THEO DANH MỤC", 6);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Mã danh mục", "Tên danh mục", "SL tồn", "Giá trị vốn (VNĐ)", "Giá trị bán lẻ (VNĐ)", "Tỷ trọng vốn (%)"));
        for (CategoryValuation c : report.byCategory()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, c.categoryCode(), styles.textCenter());
            ReportExcelSupport.setText(row, 1, c.categoryName(), styles.text());
            ReportExcelSupport.setNumber(row, 2, c.onHandQty(), styles.decimal());
            ReportExcelSupport.setNumber(row, 3, c.onHandCostValue(), styles.money());
            ReportExcelSupport.setNumber(row, 4, c.retailValue(), styles.money());
            ReportExcelSupport.setNumber(row, 5, c.sharePercent(), styles.percent());
        }

        r++;
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "4. PHÂN BỔ THEO THƯƠNG HIỆU", 6);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Mã thương hiệu", "Tên thương hiệu", "SL tồn", "Giá trị vốn (VNĐ)", "Giá trị bán lẻ (VNĐ)", "Tỷ trọng vốn (%)"));
        for (BrandValuation b : report.byBrand()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, b.brandCode(), styles.textCenter());
            ReportExcelSupport.setText(row, 1, b.brandName(), styles.text());
            ReportExcelSupport.setNumber(row, 2, b.onHandQty(), styles.decimal());
            ReportExcelSupport.setNumber(row, 3, b.onHandCostValue(), styles.money());
            ReportExcelSupport.setNumber(row, 4, b.retailValue(), styles.money());
            ReportExcelSupport.setNumber(row, 5, b.sharePercent(), styles.percent());
        }

        ReportExcelSupport.autoSizeColumns(sheet, 6);
    }

    private void buildDetailSheet(
            XSSFWorkbook workbook, ReportExcelSupport.Styles styles, InventoryValuationReportResponse report) {
        Sheet sheet = workbook.createSheet("Chi_tiet_SKU");
        int r = ReportExcelSupport.writeReportHeader(sheet, styles,
                "CHI TIẾT ĐỊNH GIÁ TỒN KHO THEO SKU",
                List.of("Thời điểm chốt: " + ReportExcelSupport.formatDateTime(report.generatedAt())
                        + " | Tổng số dòng xuất: " + report.items().content().size()
                        + " / " + report.items().totalElements()), 18);
        int headerRow = r;
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles, List.of(
                "STT", "SKU", "Sản phẩm", "Biến thể", "Màu sắc", "Kích thước", "ĐVT",
                "Danh mục", "Thương hiệu", "Kho", "Trạng thái tồn", "Tồn vật lý",
                "Đang giữ", "Khả dụng", "Đơn giá vốn", "Giá trị vốn", "Giá trị bán lẻ",
                "Ngày chưa xuất", "Tồn chậm"));
        int stt = 1;
        for (ValuationItem item : report.items().content()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setLong(row, 0, stt++, styles.integer());
            ReportExcelSupport.setText(row, 1, item.sku(), styles.text());
            ReportExcelSupport.setText(row, 2, item.productName(), styles.text());
            ReportExcelSupport.setText(row, 3, item.variantName(), styles.text());
            ReportExcelSupport.setText(row, 4, item.color(), styles.textCenter());
            ReportExcelSupport.setText(row, 5, item.size(), styles.textCenter());
            ReportExcelSupport.setText(row, 6, item.unit(), styles.textCenter());
            ReportExcelSupport.setText(row, 7, item.categoryName(), styles.text());
            ReportExcelSupport.setText(row, 8, item.brandName(), styles.text());
            ReportExcelSupport.setText(row, 9, item.warehouseCode(), styles.textCenter());
            ReportExcelSupport.setText(row, 10, item.stockStatus(), styles.textCenter());
            ReportExcelSupport.setNumber(row, 11, item.onHandQty(), styles.decimal());
            ReportExcelSupport.setNumber(row, 12, item.reservedQty(), styles.decimal());
            ReportExcelSupport.setNumber(row, 13, item.availableQty(), styles.decimal());
            ReportExcelSupport.setNumber(row, 14, item.unitCost(), styles.money());
            ReportExcelSupport.setNumber(row, 15, item.onHandCostValue(), styles.money());
            ReportExcelSupport.setNumber(row, 16, item.retailValue(), styles.money());
            ReportExcelSupport.setLong(row, 17, item.daysSinceLastOutbound(), styles.integer());
            ReportExcelSupport.setText(row, 18, item.slowMoving() ? "Có" : "Không", styles.textCenter());
        }
        sheet.createFreezePane(0, headerRow + 1);
        ReportExcelSupport.autoSizeColumns(sheet, 19);
    }

    private static int writeMoneyLine(
            Sheet sheet, int rowIdx, ReportExcelSupport.Styles styles,
            String label, BigDecimal value, boolean bold, String note) {
        Row row = sheet.createRow(rowIdx);
        ReportExcelSupport.setText(row, 0, label, bold ? styles.textBold() : styles.text());
        ReportExcelSupport.setNumber(row, 1, value, bold ? styles.moneyBold() : styles.money());
        ReportExcelSupport.setText(row, 2, note, styles.text());
        return rowIdx + 1;
    }

    private static int writeCountLine(
            Sheet sheet, int rowIdx, ReportExcelSupport.Styles styles, String label, long value, String note) {
        Row row = sheet.createRow(rowIdx);
        ReportExcelSupport.setText(row, 0, label, styles.text());
        ReportExcelSupport.setLong(row, 1, value, styles.integer());
        ReportExcelSupport.setText(row, 2, note, styles.text());
        return rowIdx + 1;
    }

    // ── PDF Generation (A4 Landscape — Top 50 SKU) ───────────────────────────

    private byte[] generatePdf(InventoryValuationReportResponse report) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 24, 24, 22, 22);
            PdfWriter.getInstance(document, out);
            document.open();

            ReportPdfSupport.Fonts fonts = ReportPdfSupport.loadVietnameseFonts();
            ReportPdfSupport.addStoreHeader(document, fonts, "BÁO CÁO ĐỊNH GIÁ TỒN KHO", List.of(
                    "Thời điểm chốt số liệu: " + ReportPdfSupport.formatDateTime(report.generatedAt())
                            + " | Cơ sở giá vốn: " + report.filters().costBasis()
                            + " | Kho: " + defaultAll(report.filters().warehouseCode()),
                    "Ngưỡng tồn chậm: " + report.filters().slowMovingDays() + " ngày"
                            + " | Trạng thái: " + (report.filters().stockStatus() == null ? "Tất cả" : report.filters().stockStatus())));

            addPdfSummaryTable(document, fonts, report);
            addPdfBreakdowns(document, fonts, report);
            addPdfTopSkuTable(document, fonts, report);
            ReportPdfSupport.addSignatureBlock(document, fonts);

            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException exception) {
            throw new IllegalStateException("Không thể kết xuất file PDF báo cáo định giá tồn kho.", exception);
        }
    }

    private void addPdfSummaryTable(
            Document document, ReportPdfSupport.Fonts fonts, InventoryValuationReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "1. TỔNG HỢP GIÁ TRỊ TỒN KHO");
        Summary s = report.summary();
        PdfPTable table = new PdfPTable(new float[]{1.7f, 1.3f, 1.7f, 1.3f});
        table.setWidthPercentage(100);
        addPair(table, fonts, "Tổng giá trị tồn kho (vốn)", ReportPdfSupport.money(s.totalOnHandCostValue()),
                "Tổng giá trị bán lẻ dự kiến", ReportPdfSupport.money(s.totalRetailValue()));
        addPair(table, fonts, "Vốn đang giữ cho đơn", ReportPdfSupport.money(s.totalReservedCostValue()),
                "Lãi gộp tiềm năng", ReportPdfSupport.money(s.potentialGrossProfit())
                        + " (" + ReportPdfSupport.percent(s.potentialGrossMarginPercent()) + ")");
        addPair(table, fonts, "Vốn khả dụng bán mới", ReportPdfSupport.money(s.totalAvailableCostValue()),
                "Hàng tồn chậm (chôn vốn)", ReportPdfSupport.money(s.slowMovingCostValue())
                        + " (" + s.slowMovingSkuCount() + " SKU)");
        addPair(table, fonts, "Tổng SKU (Còn / Thấp / Hết)",
                s.totalSkuCount() + " (" + s.inStockSkuCount() + " / " + s.lowStockSkuCount() + " / " + s.outOfStockSkuCount() + ")",
                "Cảnh báo thiếu giá vốn / bán",
                s.unvaluedSkuCount() + " / " + s.missingSellingPriceSkuCount() + " SKU");
        document.add(table);
    }

    private void addPdfBreakdowns(
            Document document, ReportPdfSupport.Fonts fonts, InventoryValuationReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "2. PHÂN BỔ GIÁ TRỊ TỒN KHO THEO DANH MỤC & THƯƠNG HIỆU");
        PdfPTable table = new PdfPTable(new float[]{1.3f, 2.3f, 0.8f, 1.4f, 1.4f, 0.9f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("Phân nhóm", "Tên", "SL tồn", "Giá trị vốn", "Giá trị bán lẻ", "Tỷ trọng vốn")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }
        boolean shade = false;
        for (CategoryValuation c : report.byCategory()) {
            table.addCell(ReportPdfSupport.bodyCell("Danh mục", fonts.small(), Element.ALIGN_CENTER, shade));
            table.addCell(ReportPdfSupport.bodyCell(c.categoryName(), fonts.small(), Element.ALIGN_LEFT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.qty(c.onHandQty()), fonts.small(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(c.onHandCostValue()), fonts.small(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(c.retailValue()), fonts.small(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.percent(c.sharePercent()), fonts.small(), Element.ALIGN_RIGHT, shade));
            shade = !shade;
        }
        for (BrandValuation b : report.byBrand()) {
            table.addCell(ReportPdfSupport.bodyCell("Thương hiệu", fonts.small(), Element.ALIGN_CENTER, shade));
            table.addCell(ReportPdfSupport.bodyCell(b.brandName(), fonts.small(), Element.ALIGN_LEFT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.qty(b.onHandQty()), fonts.small(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(b.onHandCostValue()), fonts.small(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(b.retailValue()), fonts.small(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.percent(b.sharePercent()), fonts.small(), Element.ALIGN_RIGHT, shade));
            shade = !shade;
        }
        if (report.byCategory().isEmpty() && report.byBrand().isEmpty()) {
            PdfPCell empty = ReportPdfSupport.bodyCell("Không có dữ liệu tồn kho.", fonts.small(), Element.ALIGN_CENTER, false);
            empty.setColspan(6);
            table.addCell(empty);
        }
        document.add(table);
    }

    private void addPdfTopSkuTable(
            Document document, ReportPdfSupport.Fonts fonts, InventoryValuationReportResponse report)
            throws DocumentException {
        List<ValuationItem> rows = report.items().content();
        int shown = Math.min(rows.size(), PDF_TOP_SKU_LIMIT);
        ReportPdfSupport.addSectionTitle(document, fonts,
                "3. TOP " + PDF_TOP_SKU_LIMIT + " SKU GIÁ TRỊ CAO NHẤT (Hiển thị " + shown + " / " + report.items().totalElements() + " SKU)");

        if (report.items().totalElements() > PDF_TOP_SKU_LIMIT) {
            Paragraph note = new Paragraph(
                    "Lưu ý: Bản PDF chỉ hiển thị tối đa " + PDF_TOP_SKU_LIMIT
                            + " SKU giá trị cao nhất theo bộ lọc hiện tại. Vui lòng xuất Excel (.xlsx) để xem toàn bộ danh sách.",
                    fonts.small());
            note.setSpacingAfter(4);
            document.add(note);
        }

        PdfPTable table = new PdfPTable(new float[]{0.4f, 1.2f, 2.0f, 1.0f, 0.7f, 0.7f, 0.7f, 1.15f, 1.25f, 1.25f, 0.8f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("STT", "SKU", "Sản phẩm / Biến thể", "Màu / Size", "Kho",
                "Tồn", "Giữ", "Đơn giá vốn", "Giá trị vốn", "Giá trị bán", "Chậm")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }

        if (rows.isEmpty()) {
            PdfPCell empty = ReportPdfSupport.bodyCell("Không có SKU khớp bộ lọc.", fonts.small(), Element.ALIGN_CENTER, false);
            empty.setColspan(11);
            table.addCell(empty);
        } else {
            boolean shade = false;
            for (int i = 0; i < shown; i++) {
                ValuationItem item = rows.get(i);
                String spec = ReportPdfSupport.blank(item.color()) + " / " + ReportPdfSupport.blank(item.size());
                String slowText = item.slowMoving() ? item.daysSinceLastOutbound() + " ngày" : "—";
                table.addCell(ReportPdfSupport.bodyCell(String.valueOf(i + 1), fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(item.sku(), fonts.small(), Element.ALIGN_LEFT, shade));
                table.addCell(ReportPdfSupport.bodyCell(item.productName() + " — " + item.variantName(), fonts.small(), Element.ALIGN_LEFT, shade));
                table.addCell(ReportPdfSupport.bodyCell(spec, fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(item.warehouseCode(), fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.qty(item.onHandQty()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.qty(item.reservedQty()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(item.unitCost()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(item.onHandCostValue()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(item.retailValue()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(slowText, fonts.small(), Element.ALIGN_CENTER, shade));
                shade = !shade;
            }
        }
        document.add(table);
    }

    private static void addPair(
            PdfPTable table, ReportPdfSupport.Fonts fonts,
            String label1, String val1, String label2, String val2) {
        table.addCell(ReportPdfSupport.labelCell(label1, fonts));
        table.addCell(ReportPdfSupport.bodyCell(val1, fonts.smallBold(), Element.ALIGN_RIGHT, false));
        table.addCell(ReportPdfSupport.labelCell(label2, fonts));
        table.addCell(ReportPdfSupport.bodyCell(val2, fonts.smallBold(), Element.ALIGN_RIGHT, false));
    }

    private static String defaultAll(String value) {
        return value == null || value.isBlank() ? "Tất cả" : value;
    }
}
