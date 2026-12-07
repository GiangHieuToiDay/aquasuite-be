package com.aquasuite.ims.service.dashboard.export;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.BrandBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.CategoryBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.ChannelBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.OrderTypeBreakdown;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Summary;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.TopProductItem;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.TrendPoint;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Kết xuất Báo cáo Phân tích Doanh thu sang Excel (.xlsx) hoặc PDF (.pdf). */
@Component
public class RevenueReportExporter {
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    public ExportedReportFile export(RevenueReportResponse report, ReportExportFormat format) {
        String fileName = "bao-cao-doanh-thu-"
                + FILE_DATE.format(report.period().from()) + "-"
                + FILE_DATE.format(report.period().to()) + "." + format.extension();
        byte[] bytes = format == ReportExportFormat.PDF ? generatePdf(report) : generateExcel(report);
        return new ExportedReportFile(fileName, format.contentType(), bytes);
    }

    private byte[] generateExcel(RevenueReportResponse report) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ReportExcelSupport.Styles styles = ReportExcelSupport.createStyles(workbook);
            buildOverviewSheet(workbook, styles, report);
            buildTrendSheet(workbook, styles, report);
            buildCategoryBrandSheet(workbook, styles, report);
            buildTopProductsSheet(workbook, styles, report);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể kết xuất file Excel báo cáo doanh thu.", exception);
        }
    }

    private void buildOverviewSheet(
            XSSFWorkbook workbook, ReportExcelSupport.Styles styles, RevenueReportResponse report) {
        Sheet sheet = workbook.createSheet("Tong_quan");
        List<String> meta = List.of(
                "Kỳ báo cáo: " + ReportExcelSupport.formatDate(report.period().from())
                        + " — " + ReportExcelSupport.formatDate(report.period().to())
                        + " | So sánh kỳ trước: " + ReportExcelSupport.formatDate(report.period().previousFrom())
                        + " — " + ReportExcelSupport.formatDate(report.period().previousTo()),
                "Cơ sở: " + report.period().basis() + " | Độ phân giải: " + report.period().granularity()
                        + " | Kênh: " + defaultAll(report.filters().channel())
                        + " | Loại đơn: " + defaultAll(report.filters().orderType()),
                "Ngày lập: " + ReportExcelSupport.DATE_TIME_FORMAT.format(Instant.now()));

        int r = ReportExcelSupport.writeReportHeader(sheet, styles, "BÁO CÁO PHÂN TÍCH DOANH THU", meta, 5);
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "1. CHỈ SỐ TỔNG HỢP (KPI)", 5);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Chỉ tiêu", "Kỳ này", "Kỳ trước", "Tăng trưởng (%)", "Ghi chú"));

        Summary s = report.summary();
        r = writeKpiRow(sheet, r, styles, "Doanh thu chính (" + report.period().basis() + ")",
                s.primaryRevenue(), s.previousPrimaryRevenue(), s.revenueGrowthPercent(), true, "VNĐ");
        r = writeKpiCountRow(sheet, r, styles, "Số chứng từ (" + report.period().basis() + ")",
                s.documentCount(), s.previousDocumentCount(), s.documentCountGrowthPercent(), "Đơn / Hóa đơn");
        r = writeKpiRow(sheet, r, styles, "Giá trị trung bình / chứng từ",
                s.averageDocumentValue(), s.previousAverageDocumentValue(), null, false, "VNĐ");
        r = writeKpiRow(sheet, r, styles, "Doanh số đơn hàng gộp (subtotal)",
                s.grossOrderSales(), null, null, false, "Đơn PROCESSING / COMPLETED");
        r = writeKpiRow(sheet, r, styles, "Chiết khấu cấp đơn",
                s.orderDiscountAmount(), null, null, false, "VNĐ");
        r = writeKpiRow(sheet, r, styles, "Doanh thu đơn hàng đã xác nhận",
                s.confirmedOrderRevenue(), null, null, false, s.confirmedOrderCount() + " đơn");
        r = writeKpiRow(sheet, r, styles, "Doanh thu hóa đơn đã phát hành (ISSUED)",
                s.invoicedRevenue(), null, null, false, s.issuedInvoiceCount() + " hóa đơn");
        r = writeKpiRow(sheet, r, styles, "Tiền thực thu đã xác minh",
                s.collectedCash(), null, null, false, "Phiếu thu VERIFIED");
        r = writeKpiRow(sheet, r, styles, "Tiền hoàn khách đã xác minh",
                s.refundedCash(), null, null, false, "CUSTOMER_REFUND VERIFIED");
        r = writeKpiRow(sheet, r, styles, "Tiền thu thuần (Thu - Hoàn)",
                s.netCash(), s.previousNetCash(), null, true, "VNĐ");

        r++;
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "2. DOANH THU THEO KÊNH BÁN", 5);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Kênh bán", "Số chứng từ", "Doanh thu (VNĐ)", "Tỷ trọng (%)", "Giá trị TB (VNĐ)"));
        for (ChannelBreakdown c : report.byChannel()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, c.channel(), styles.text());
            ReportExcelSupport.setLong(row, 1, c.documentCount(), styles.integer());
            ReportExcelSupport.setNumber(row, 2, c.revenue(), styles.money());
            ReportExcelSupport.setNumber(row, 3, c.sharePercent(), styles.percent());
            ReportExcelSupport.setNumber(row, 4, c.averageDocumentValue(), styles.money());
        }

        r++;
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "3. DOANH THU THEO LOẠI ĐƠN", 5);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Loại đơn", "Số chứng từ", "Doanh thu (VNĐ)", "Tỷ trọng (%)", "Giá trị TB (VNĐ)"));
        for (OrderTypeBreakdown ot : report.byOrderType()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, ot.orderType(), styles.text());
            ReportExcelSupport.setLong(row, 1, ot.documentCount(), styles.integer());
            ReportExcelSupport.setNumber(row, 2, ot.revenue(), styles.money());
            ReportExcelSupport.setNumber(row, 3, ot.sharePercent(), styles.percent());
            ReportExcelSupport.setNumber(row, 4, ot.averageDocumentValue(), styles.money());
        }

        ReportExcelSupport.autoSizeColumns(sheet, 5);
    }

    private void buildTrendSheet(
            XSSFWorkbook workbook, ReportExcelSupport.Styles styles, RevenueReportResponse report) {
        Sheet sheet = workbook.createSheet("Xu_huong");
        int r = ReportExcelSupport.writeReportHeader(sheet, styles,
                "XU HƯỚNG DOANH THU (" + report.period().granularity() + ")",
                List.of("Kỳ: " + ReportExcelSupport.formatDate(report.period().from())
                        + " — " + ReportExcelSupport.formatDate(report.period().to())), 6);
        int headerRow = r;
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Mốc thời gian", "Số chứng từ", "Doanh thu chính (VNĐ)",
                        "Doanh thu hóa đơn (VNĐ)", "Thực thu (VNĐ)", "Hoàn khách (VNĐ)"));
        for (TrendPoint p : report.trend()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, p.label(), styles.textCenter());
            ReportExcelSupport.setLong(row, 1, p.documentCount(), styles.integer());
            ReportExcelSupport.setNumber(row, 2, p.revenue(), styles.money());
            ReportExcelSupport.setNumber(row, 3, p.invoicedRevenue(), styles.money());
            ReportExcelSupport.setNumber(row, 4, p.collectedCash(), styles.money());
            ReportExcelSupport.setNumber(row, 5, p.refundedCash(), styles.money());
        }
        sheet.createFreezePane(0, headerRow + 1);
        ReportExcelSupport.autoSizeColumns(sheet, 6);
    }

    private void buildCategoryBrandSheet(
            XSSFWorkbook workbook, ReportExcelSupport.Styles styles, RevenueReportResponse report) {
        Sheet sheet = workbook.createSheet("Danh_muc_Thuong_hieu");
        int r = ReportExcelSupport.writeReportHeader(sheet, styles,
                "DOANH THU THEO DANH MỤC & THƯƠNG HIỆU",
                List.of("Kỳ: " + ReportExcelSupport.formatDate(report.period().from())
                        + " — " + ReportExcelSupport.formatDate(report.period().to())), 6);

        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "1. THEO DANH MỤC", 6);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Mã danh mục", "Tên danh mục", "Số chứng từ", "SL bán", "Doanh thu (VNĐ)", "Tỷ trọng (%)"));
        for (CategoryBreakdown c : report.byCategory()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, c.categoryCode(), styles.textCenter());
            ReportExcelSupport.setText(row, 1, c.categoryName(), styles.text());
            ReportExcelSupport.setLong(row, 2, c.documentCount(), styles.integer());
            ReportExcelSupport.setNumber(row, 3, c.quantitySold(), styles.decimal());
            ReportExcelSupport.setNumber(row, 4, c.revenue(), styles.money());
            ReportExcelSupport.setNumber(row, 5, c.sharePercent(), styles.percent());
        }

        r++;
        r = ReportExcelSupport.writeSectionTitle(sheet, r, styles, "2. THEO THƯƠNG HIỆU", 6);
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("Mã thương hiệu", "Tên thương hiệu", "Số chứng từ", "SL bán", "Doanh thu (VNĐ)", "Tỷ trọng (%)"));
        for (BrandBreakdown b : report.byBrand()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setText(row, 0, b.brandCode(), styles.textCenter());
            ReportExcelSupport.setText(row, 1, b.brandName(), styles.text());
            ReportExcelSupport.setLong(row, 2, b.documentCount(), styles.integer());
            ReportExcelSupport.setNumber(row, 3, b.quantitySold(), styles.decimal());
            ReportExcelSupport.setNumber(row, 4, b.revenue(), styles.money());
            ReportExcelSupport.setNumber(row, 5, b.sharePercent(), styles.percent());
        }
        ReportExcelSupport.autoSizeColumns(sheet, 6);
    }

    private void buildTopProductsSheet(
            XSSFWorkbook workbook, ReportExcelSupport.Styles styles, RevenueReportResponse report) {
        Sheet sheet = workbook.createSheet("Top_SKU");
        int r = ReportExcelSupport.writeReportHeader(sheet, styles,
                "TOP " + report.filters().topLimit() + " SKU BÁN CHẠY NHẤT",
                List.of("Kỳ: " + ReportExcelSupport.formatDate(report.period().from())
                        + " — " + ReportExcelSupport.formatDate(report.period().to())), 10);
        int headerRow = r;
        r = ReportExcelSupport.writeTableHeader(sheet, r, styles,
                List.of("STT", "SKU", "Tên sản phẩm", "Biến thể", "Màu sắc", "Kích thước",
                        "Danh mục", "Thương hiệu", "SL bán", "Doanh thu (VNĐ)", "Tỷ trọng (%)"));
        int stt = 1;
        for (TopProductItem item : report.topProducts()) {
            Row row = sheet.createRow(r++);
            ReportExcelSupport.setLong(row, 0, stt++, styles.integer());
            ReportExcelSupport.setText(row, 1, item.sku(), styles.text());
            ReportExcelSupport.setText(row, 2, item.productName(), styles.text());
            ReportExcelSupport.setText(row, 3, item.variantName(), styles.text());
            ReportExcelSupport.setText(row, 4, item.color(), styles.textCenter());
            ReportExcelSupport.setText(row, 5, item.size(), styles.textCenter());
            ReportExcelSupport.setText(row, 6, item.categoryName(), styles.text());
            ReportExcelSupport.setText(row, 7, item.brandName(), styles.text());
            ReportExcelSupport.setNumber(row, 8, item.quantitySold(), styles.decimal());
            ReportExcelSupport.setNumber(row, 9, item.revenue(), styles.money());
            ReportExcelSupport.setNumber(row, 10, item.sharePercent(), styles.percent());
        }
        sheet.createFreezePane(0, headerRow + 1);
        ReportExcelSupport.autoSizeColumns(sheet, 11);
    }

    private static int writeKpiRow(
            Sheet sheet, int rowIdx, ReportExcelSupport.Styles styles,
            String label, BigDecimal current, BigDecimal previous, BigDecimal growth, boolean bold, String note) {
        Row row = sheet.createRow(rowIdx);
        ReportExcelSupport.setText(row, 0, label, bold ? styles.textBold() : styles.text());
        ReportExcelSupport.setNumber(row, 1, current, bold ? styles.moneyBold() : styles.money());
        ReportExcelSupport.setNullableNumber(row, 2, previous, styles.money(), styles.textCenter());
        ReportExcelSupport.setNullableNumber(row, 3, growth, styles.percent(), styles.textCenter());
        ReportExcelSupport.setText(row, 4, note, styles.text());
        return rowIdx + 1;
    }

    private static int writeKpiCountRow(
            Sheet sheet, int rowIdx, ReportExcelSupport.Styles styles,
            String label, long current, long previous, BigDecimal growth, String note) {
        Row row = sheet.createRow(rowIdx);
        ReportExcelSupport.setText(row, 0, label, styles.text());
        ReportExcelSupport.setLong(row, 1, current, styles.integer());
        ReportExcelSupport.setLong(row, 2, previous, styles.integer());
        ReportExcelSupport.setNullableNumber(row, 3, growth, styles.percent(), styles.textCenter());
        ReportExcelSupport.setText(row, 4, note, styles.text());
        return rowIdx + 1;
    }

    // ── PDF Generation (A4 Portrait) ─────────────────────────────────────────

    private byte[] generatePdf(RevenueReportResponse report) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 28, 28, 26, 26);
            PdfWriter.getInstance(document, out);
            document.open();

            ReportPdfSupport.Fonts fonts = ReportPdfSupport.loadVietnameseFonts();
            ReportPdfSupport.addStoreHeader(document, fonts, "BÁO CÁO PHÂN TÍCH DOANH THU", List.of(
                    "Kỳ báo cáo: " + ReportPdfSupport.formatDate(report.period().from())
                            + " — " + ReportPdfSupport.formatDate(report.period().to())
                            + " (Cơ sở: " + report.period().basis() + " | Độ phân giải: " + report.period().granularity() + ")",
                    "Bộ lọc: Kênh = " + defaultAll(report.filters().channel())
                            + " | Loại đơn = " + defaultAll(report.filters().orderType())
                            + " | Ngày lập: " + ReportPdfSupport.DATE_TIME_FORMAT.format(Instant.now())));

            addPdfKpiTable(document, fonts, report);
            addPdfChannelAndOrderType(document, fonts, report);
            addPdfCategoryTable(document, fonts, report);
            addPdfBrandTable(document, fonts, report);
            addPdfTopProductsTable(document, fonts, report);
            addPdfTrendTable(document, fonts, report);
            ReportPdfSupport.addSignatureBlock(document, fonts);

            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException exception) {
            throw new IllegalStateException("Không thể kết xuất file PDF báo cáo doanh thu.", exception);
        }
    }

    private void addPdfKpiTable(Document document, ReportPdfSupport.Fonts fonts, RevenueReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "1. CHỈ SỐ TỔNG HỢP (KPI)");
        PdfPTable table = new PdfPTable(new float[]{2.4f, 1.4f, 1.4f, 1.0f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("Chỉ tiêu", "Kỳ này", "Kỳ trước", "Tăng trưởng")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }
        Summary s = report.summary();
        addPdfKpiRow(table, fonts, "Doanh thu chính (" + report.period().basis() + ")",
                ReportPdfSupport.money(s.primaryRevenue()), ReportPdfSupport.money(s.previousPrimaryRevenue()),
                ReportPdfSupport.percent(s.revenueGrowthPercent()), true, false);
        addPdfKpiRow(table, fonts, "Số chứng từ (" + report.period().basis() + ")",
                String.valueOf(s.documentCount()), String.valueOf(s.previousDocumentCount()),
                ReportPdfSupport.percent(s.documentCountGrowthPercent()), false, true);
        addPdfKpiRow(table, fonts, "Giá trị trung bình / chứng từ",
                ReportPdfSupport.money(s.averageDocumentValue()), ReportPdfSupport.money(s.previousAverageDocumentValue()),
                "—", false, false);
        addPdfKpiRow(table, fonts, "Doanh thu hóa đơn đã phát hành (ISSUED)",
                ReportPdfSupport.money(s.invoicedRevenue()), "—", "—", false, true);
        addPdfKpiRow(table, fonts, "Thực thu / Hoàn khách / Thu thuần",
                ReportPdfSupport.money(s.collectedCash()) + " / " + ReportPdfSupport.money(s.refundedCash()),
                ReportPdfSupport.money(s.netCash()), "—", true, false);
        document.add(table);
    }

    private void addPdfChannelAndOrderType(Document document, ReportPdfSupport.Fonts fonts, RevenueReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "2. PHÂN BỔ THEO KÊNH BÁN & LOẠI ĐƠN");
        PdfPTable table = new PdfPTable(new float[]{1.8f, 0.9f, 1.6f, 0.9f, 1.4f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("Nhóm", "Số chứng từ", "Doanh thu", "Tỷ trọng", "Giá trị TB")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }
        boolean shade = false;
        for (ChannelBreakdown c : report.byChannel()) {
            table.addCell(ReportPdfSupport.bodyCell("Kênh: " + c.channel(), fonts.normal(), Element.ALIGN_LEFT, shade));
            table.addCell(ReportPdfSupport.bodyCell(String.valueOf(c.documentCount()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(c.revenue()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.percent(c.sharePercent()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(c.averageDocumentValue()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            shade = !shade;
        }
        for (OrderTypeBreakdown ot : report.byOrderType()) {
            table.addCell(ReportPdfSupport.bodyCell("Loại đơn: " + ot.orderType(), fonts.normal(), Element.ALIGN_LEFT, shade));
            table.addCell(ReportPdfSupport.bodyCell(String.valueOf(ot.documentCount()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(ot.revenue()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.percent(ot.sharePercent()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(ot.averageDocumentValue()), fonts.normal(), Element.ALIGN_RIGHT, shade));
            shade = !shade;
        }
        if (report.byChannel().isEmpty() && report.byOrderType().isEmpty()) {
            addEmptyRow(table, fonts, 5, "Không có dữ liệu trong kỳ.");
        }
        document.add(table);
    }

    private void addPdfCategoryTable(Document document, ReportPdfSupport.Fonts fonts, RevenueReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "3. DOANH THU THEO DANH MỤC");
        PdfPTable table = new PdfPTable(new float[]{1.0f, 2.2f, 0.9f, 1.5f, 0.9f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("Mã", "Danh mục", "SL bán", "Doanh thu", "Tỷ trọng")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }
        if (report.byCategory().isEmpty()) {
            addEmptyRow(table, fonts, 5, "Không có dữ liệu danh mục.");
        } else {
            boolean shade = false;
            for (CategoryBreakdown c : report.byCategory()) {
                table.addCell(ReportPdfSupport.bodyCell(c.categoryCode(), fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(c.categoryName(), fonts.small(), Element.ALIGN_LEFT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.qty(c.quantitySold()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(c.revenue()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.percent(c.sharePercent()), fonts.small(), Element.ALIGN_RIGHT, shade));
                shade = !shade;
            }
        }
        document.add(table);
    }

    private void addPdfBrandTable(Document document, ReportPdfSupport.Fonts fonts, RevenueReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "4. DOANH THU THEO THƯƠNG HIỆU");
        PdfPTable table = new PdfPTable(new float[]{1.0f, 2.2f, 0.9f, 1.5f, 0.9f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("Mã", "Thương hiệu", "SL bán", "Doanh thu", "Tỷ trọng")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }
        if (report.byBrand().isEmpty()) {
            addEmptyRow(table, fonts, 5, "Không có dữ liệu thương hiệu.");
        } else {
            boolean shade = false;
            for (BrandBreakdown b : report.byBrand()) {
                table.addCell(ReportPdfSupport.bodyCell(b.brandCode(), fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(b.brandName(), fonts.small(), Element.ALIGN_LEFT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.qty(b.quantitySold()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(b.revenue()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.percent(b.sharePercent()), fonts.small(), Element.ALIGN_RIGHT, shade));
                shade = !shade;
            }
        }
        document.add(table);
    }

    private void addPdfTopProductsTable(Document document, ReportPdfSupport.Fonts fonts, RevenueReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "5. TOP " + report.filters().topLimit() + " SKU BÁN CHẠY NHẤT");
        PdfPTable table = new PdfPTable(new float[]{0.45f, 1.3f, 2.2f, 1.2f, 0.75f, 1.35f, 0.8f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("STT", "SKU", "Sản phẩm / Biến thể", "Màu / Size", "SL", "Doanh thu", "Tỷ trọng")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }
        if (report.topProducts().isEmpty()) {
            addEmptyRow(table, fonts, 7, "Không có dữ liệu SKU bán chạy.");
        } else {
            int stt = 1;
            boolean shade = false;
            for (TopProductItem item : report.topProducts()) {
                String spec = ReportPdfSupport.blank(item.color()) + " / " + ReportPdfSupport.blank(item.size());
                table.addCell(ReportPdfSupport.bodyCell(String.valueOf(stt++), fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(item.sku(), fonts.small(), Element.ALIGN_LEFT, shade));
                table.addCell(ReportPdfSupport.bodyCell(item.productName() + " — " + item.variantName(), fonts.small(), Element.ALIGN_LEFT, shade));
                table.addCell(ReportPdfSupport.bodyCell(spec, fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.qty(item.quantitySold()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(item.revenue()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.percent(item.sharePercent()), fonts.small(), Element.ALIGN_RIGHT, shade));
                shade = !shade;
            }
        }
        document.add(table);
    }

    private void addPdfTrendTable(Document document, ReportPdfSupport.Fonts fonts, RevenueReportResponse report)
            throws DocumentException {
        ReportPdfSupport.addSectionTitle(document, fonts, "6. XU HƯỚNG THEO THỜI GIAN (" + report.period().granularity() + ")");
        PdfPTable table = new PdfPTable(new float[]{1.5f, 0.7f, 1.35f, 1.35f, 1.3f, 1.15f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : List.of("Mốc", "Số CT", "Doanh thu", "Hóa đơn", "Thực thu", "Hoàn khách")) {
            table.addCell(ReportPdfSupport.headerCell(h, fonts));
        }
        if (report.trend().isEmpty()) {
            addEmptyRow(table, fonts, 6, "Không có dữ liệu xu hướng.");
        } else {
            boolean shade = false;
            for (TrendPoint p : report.trend()) {
                table.addCell(ReportPdfSupport.bodyCell(p.label(), fonts.small(), Element.ALIGN_CENTER, shade));
                table.addCell(ReportPdfSupport.bodyCell(String.valueOf(p.documentCount()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(p.revenue()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(p.invoicedRevenue()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(p.collectedCash()), fonts.small(), Element.ALIGN_RIGHT, shade));
                table.addCell(ReportPdfSupport.bodyCell(ReportPdfSupport.money(p.refundedCash()), fonts.small(), Element.ALIGN_RIGHT, shade));
                shade = !shade;
            }
        }
        document.add(table);
    }

    private static void addPdfKpiRow(
            PdfPTable table, ReportPdfSupport.Fonts fonts,
            String label, String current, String previous, String growth, boolean bold, boolean shaded) {
        var font = bold ? fonts.bold() : fonts.normal();
        table.addCell(ReportPdfSupport.bodyCell(label, font, Element.ALIGN_LEFT, shaded));
        table.addCell(ReportPdfSupport.bodyCell(current, font, Element.ALIGN_RIGHT, shaded));
        table.addCell(ReportPdfSupport.bodyCell(previous, font, Element.ALIGN_RIGHT, shaded));
        table.addCell(ReportPdfSupport.bodyCell(growth, font, Element.ALIGN_RIGHT, shaded));
    }

    private static void addEmptyRow(PdfPTable table, ReportPdfSupport.Fonts fonts, int cols, String message) {
        PdfPCell cell = ReportPdfSupport.bodyCell(message, fonts.small(), Element.ALIGN_CENTER, false);
        cell.setColspan(cols);
        table.addCell(cell);
    }

    private static String defaultAll(String value) {
        return value == null || value.isBlank() ? "Tất cả" : value;
    }
}
