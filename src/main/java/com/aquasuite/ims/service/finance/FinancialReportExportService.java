package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.response.DebtAgingPartnerRowResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingReportResponse;
import com.aquasuite.ims.dto.finance.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.finance.response.InventoryValuationRowResponse;
import com.aquasuite.ims.dto.finance.response.PnlLineItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.RevenueDimensionRowResponse;
import com.aquasuite.ims.dto.finance.response.RevenueReportResponse;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.finance.FinancialReportErrorCode;
import com.aquasuite.ims.util.StoreDocumentProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FinancialReportExportService {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VN_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Color HEADER_BLUE = new Color(30, 64, 175);
    private static final Color SUBTOTAL_BLUE = new Color(239, 246, 255);
    private static final Color BORDER_COLOR = new Color(148, 163, 184);

    private final FinancialReportService reportService;

    public StatementDocument exportExcel(
            String type,
            LocalDate from,
            LocalDate to,
            String groupBy,
            LocalDate asOfDate,
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            String keyword) {
        String normalizedType = normalizeExportType(type);
        return switch (normalizedType) {
            case "REVENUE" -> exportRevenueExcel(reportService.getRevenueReport(from, to, groupBy));
            case "PNL" -> exportPnlExcel(reportService.getPnlReport(from, to));
            case "AR_AGING" -> exportDebtAgingExcel(reportService.getDebtAgingReport("AR", asOfDate));
            case "AP_AGING" -> exportDebtAgingExcel(reportService.getDebtAgingReport("AP", asOfDate));
            case "INVENTORY" -> exportInventoryValuationExcel(
                    reportService.getInventoryValuationReport(warehouseCode, categoryId, brandId, keyword));
            default -> throw new AppException(FinancialReportErrorCode.UNSUPPORTED_REPORT_TYPE, String.valueOf(type));
        };
    }

    public StatementDocument exportPdf(
            String type,
            LocalDate from,
            LocalDate to,
            String groupBy,
            LocalDate asOfDate,
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            String keyword) {
        String normalizedType = normalizeExportType(type);
        return switch (normalizedType) {
            case "REVENUE" -> exportRevenuePdf(reportService.getRevenueReport(from, to, groupBy));
            case "PNL" -> exportPnlPdf(reportService.getPnlReport(from, to));
            case "AR_AGING" -> exportDebtAgingPdf(reportService.getDebtAgingReport("AR", asOfDate));
            case "AP_AGING" -> exportDebtAgingPdf(reportService.getDebtAgingReport("AP", asOfDate));
            case "INVENTORY" -> exportInventoryValuationPdf(
                    reportService.getInventoryValuationReport(warehouseCode, categoryId, brandId, keyword));
            default -> throw new AppException(FinancialReportErrorCode.UNSUPPORTED_REPORT_TYPE, String.valueOf(type));
        };
    }

    // ── Excel Generators ────────────────────────────────────────────────────

    public StatementDocument exportRevenueExcel(RevenueReportResponse report) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Bao_cao_Doanh_thu");
            ExcelStyles styles = createExcelStyles(workbook);

            int colCount = 10;
            int rowIdx = writeExcelHeader(
                    sheet, styles, colCount,
                    "BÁO CÁO DOANH THU VÀ LỢI NHUẬN GỘP",
                    "Kỳ báo cáo: " + formatDate(report.fromDate()) + " - " + formatDate(report.toDate())
                            + " | Nhóm theo: " + report.groupBy(),
                    "Báo cáo quản trị doanh thu");

            String[] headers = {
                "STT", "Phân nhóm (" + report.groupBy() + ")", "Số đơn", "SL bán",
                "Doanh thu gộp (VNĐ)", "Giảm trừ (VNĐ)", "Doanh thu thuần (VNĐ)",
                "Giá vốn (VNĐ)", "Lợi nhuận gộp (VNĐ)", "Biên LN gộp (%)"
            };
            rowIdx = writeTableHeaderRow(sheet, styles, rowIdx, headers);

            List<RevenueDimensionRowResponse> rows = report.rows() != null ? report.rows() : List.of();
            for (int i = 0; i < rows.size(); i++) {
                RevenueDimensionRowResponse item = rows.get(i);
                Row r = sheet.createRow(rowIdx++);
                setTextCell(r, 0, String.valueOf(i + 1), styles.centerText());
                setTextCell(r, 1, item.dimensionLabel(), styles.leftText());
                setIntegerCell(r, 2, item.orderCount(), styles.qty());
                setDecimalCell(r, 3, item.quantitySold(), styles.qty());
                setCurrencyCell(r, 4, item.grossRevenue(), styles.currency());
                setCurrencyCell(r, 5, item.discountAmount(), styles.currency());
                setCurrencyCell(r, 6, item.netRevenue(), styles.currency());
                setCurrencyCell(r, 7, item.cogs(), styles.currency());
                setCurrencyCell(r, 8, item.grossProfit(), styles.currency());
                setDecimalCell(r, 9, item.grossMarginPercent(), styles.percent());
            }

            Row totalRow = sheet.createRow(rowIdx);
            setTextCell(totalRow, 0, "", styles.totalText());
            setTextCell(totalRow, 1, "TỔNG CỘNG", styles.totalText());
            setIntegerCell(totalRow, 2, report.totalOrders(), styles.totalCurrency());
            setTextCell(totalRow, 3, "", styles.totalText());
            setCurrencyCell(totalRow, 4, report.grossRevenue(), styles.totalCurrency());
            setCurrencyCell(totalRow, 5, report.discountAmount(), styles.totalCurrency());
            setCurrencyCell(totalRow, 6, report.netRevenue(), styles.totalCurrency());
            setCurrencyCell(totalRow, 7, report.cogs(), styles.totalCurrency());
            setCurrencyCell(totalRow, 8, report.grossProfit(), styles.totalCurrency());
            setDecimalCell(totalRow, 9, report.grossMarginPercent(), styles.totalPercent());

            autoSizeColumns(sheet, colCount);
            workbook.write(out);
            return new StatementDocument(
                    "bao-cao-doanh-thu-" + formatFileDate(report.fromDate()) + "-" + formatFileDate(report.toDate()) + ".xlsx",
                    out.toByteArray());
        } catch (IOException ex) {
            log.error("Failed to generate revenue Excel export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    public StatementDocument exportPnlExcel(PnlReportResponse report) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Ket_qua_HDKD_B02_DNN");
            ExcelStyles styles = createExcelStyles(workbook);

            int colCount = 8;
            int rowIdx = writeExcelHeader(
                    sheet, styles, colCount,
                    "BÁO CÁO KẾT QUẢ HOẠT ĐỘNG KINH DOANH",
                    "Kỳ này: " + formatDate(report.fromDate()) + " - " + formatDate(report.toDate())
                            + " | Kỳ trước: " + formatDate(report.previousFromDate()) + " - " + formatDate(report.previousToDate()),
                    "Mẫu số B02-DNN (Ban hành theo TT 133/2016/TT-BTC)");

            String[] headers = {
                "Mã số", "Chỉ tiêu", "Kỳ này (VNĐ)", "Kỳ trước (VNĐ)",
                "Chênh lệch (VNĐ)", "Biến động (%)", "Tỷ trọng / DTT (%)", "Ghi chú"
            };
            rowIdx = writeTableHeaderRow(sheet, styles, rowIdx, headers);

            List<PnlLineItemResponse> lines = report.lines() != null ? report.lines() : List.of();
            for (PnlLineItemResponse line : lines) {
                boolean highlight = isPnlSummaryLine(line.lineCode());
                CellStyle textStyle = highlight ? styles.totalText() : styles.leftText();
                CellStyle centerStyle = highlight ? styles.totalCenter() : styles.centerText();
                CellStyle currStyle = highlight ? styles.totalCurrency() : styles.currency();
                CellStyle pctStyle = highlight ? styles.totalPercent() : styles.percent();

                Row r = sheet.createRow(rowIdx++);
                setTextCell(r, 0, line.lineCode(), centerStyle);
                setTextCell(r, 1, line.lineName(), textStyle);
                setCurrencyCell(r, 2, line.currentPeriodAmount(), currStyle);
                setCurrencyCell(r, 3, line.previousPeriodAmount(), currStyle);
                setCurrencyCell(r, 4, line.changeAmount(), currStyle);
                if (line.changePercent() != null) {
                    setDecimalCell(r, 5, line.changePercent(), pctStyle);
                } else {
                    setTextCell(r, 5, "—", centerStyle);
                }
                setDecimalCell(r, 6, line.revenueSharePercent(), pctStyle);
                setTextCell(r, 7, line.detailNote() != null ? line.detailNote() : line.formulaNote(), textStyle);
            }

            rowIdx++;
            Row noteRow = sheet.createRow(rowIdx);
            setTextCell(noteRow, 0, report.taxNote(), styles.subtitle());
            sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, colCount - 1));

            autoSizeColumns(sheet, colCount);
            workbook.write(out);
            return new StatementDocument(
                    "bao-cao-ket-qua-kinh-doanh-B02DNN-" + formatFileDate(report.fromDate()) + "-" + formatFileDate(report.toDate()) + ".xlsx",
                    out.toByteArray());
        } catch (IOException ex) {
            log.error("Failed to generate P&L Excel export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    public StatementDocument exportDebtAgingExcel(DebtAgingReportResponse report) {
        boolean isAr = "AR".equalsIgnoreCase(report.agingType());
        String sheetName = isAr ? "Tuoi_no_Phai_thu_AR" : "Tuoi_no_Phai_tra_AP";
        String title = isAr
                ? "BÁO CÁO PHÂN TÍCH TUỔI NỢ PHẢI THU KHÁCH HÀNG (AR)"
                : "BÁO CÁO PHÂN TÍCH TUỔI NỢ PHẢI TRẢ NHÀ CUNG CẤP (AP)";

        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(sheetName);
            ExcelStyles styles = createExcelStyles(workbook);

            int colCount = 12;
            int rowIdx = writeExcelHeader(
                    sheet, styles, colCount,
                    title,
                    "Tính đến ngày: " + formatDate(report.asOfDate()),
                    "Báo cáo tuổi nợ " + report.agingType());

            String[] headers = {
                "STT", "Mã đối tác", isAr ? "Khách hàng" : "Nhà cung cấp", "Điện thoại",
                "Số HĐ mở", "Hạn TT sớm nhất", "Trong hạn (VNĐ)", "Quá hạn 1-30 ngày",
                "Quá hạn 31-60 ngày", "Quá hạn 61-90 ngày", "Quá hạn >90 ngày", "Tổng dư nợ (VNĐ)"
            };
            rowIdx = writeTableHeaderRow(sheet, styles, rowIdx, headers);

            List<DebtAgingPartnerRowResponse> rows = report.rows() != null ? report.rows() : List.of();
            for (int i = 0; i < rows.size(); i++) {
                DebtAgingPartnerRowResponse item = rows.get(i);
                Row r = sheet.createRow(rowIdx++);
                setTextCell(r, 0, String.valueOf(i + 1), styles.centerText());
                setTextCell(r, 1, item.partnerCode(), styles.centerText());
                setTextCell(r, 2, item.partnerName(), styles.leftText());
                setTextCell(r, 3, blank(item.phone()), styles.centerText());
                setIntegerCell(r, 4, item.openInvoiceCount(), styles.qty());
                setTextCell(r, 5, formatDate(item.earliestDueDate()), styles.centerText());
                setCurrencyCell(r, 6, item.currentAmount(), styles.currency());
                setCurrencyCell(r, 7, item.overdue1To30(), styles.currency());
                setCurrencyCell(r, 8, item.overdue31To60(), styles.currency());
                setCurrencyCell(r, 9, item.overdue61To90(), styles.currency());
                setCurrencyCell(r, 10, item.overdueOver90(), styles.currency());
                setCurrencyCell(r, 11, item.totalRemaining(), styles.currency());
            }

            Row totalRow = sheet.createRow(rowIdx);
            setTextCell(totalRow, 0, "", styles.totalText());
            setTextCell(totalRow, 1, "", styles.totalText());
            setTextCell(totalRow, 2, "TỔNG CỘNG (" + report.totalPartners() + " đối tác)", styles.totalText());
            setTextCell(totalRow, 3, "", styles.totalText());
            setIntegerCell(totalRow, 4, report.totalOpenInvoices(), styles.totalCurrency());
            setTextCell(totalRow, 5, "", styles.totalText());
            setCurrencyCell(totalRow, 6, report.totalCurrentAmount(), styles.totalCurrency());
            setCurrencyCell(totalRow, 7, report.totalOverdue1To30(), styles.totalCurrency());
            setCurrencyCell(totalRow, 8, report.totalOverdue31To60(), styles.totalCurrency());
            setCurrencyCell(totalRow, 9, report.totalOverdue61To90(), styles.totalCurrency());
            setCurrencyCell(totalRow, 10, report.totalOverdueOver90(), styles.totalCurrency());
            setCurrencyCell(totalRow, 11, report.grandTotalRemaining(), styles.totalCurrency());

            autoSizeColumns(sheet, colCount);
            workbook.write(out);
            return new StatementDocument(
                    "bao-cao-tuoi-no-" + report.agingType().toLowerCase(Locale.ROOT) + "-" + formatFileDate(report.asOfDate()) + ".xlsx",
                    out.toByteArray());
        } catch (IOException ex) {
            log.error("Failed to generate debt aging Excel export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    public StatementDocument exportInventoryValuationExcel(InventoryValuationReportResponse report) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Dinh_gia_Ton_kho");
            ExcelStyles styles = createExcelStyles(workbook);

            int colCount = 12;
            int rowIdx = writeExcelHeader(
                    sheet, styles, colCount,
                    "BÁO CÁO ĐỊNH GIÁ TỒN KHO THEO GIÁ VỐN",
                    "Ngày lập: " + formatDate(report.asOfDate())
                            + (report.warehouseCode() != null ? " | Kho: " + report.warehouseCode() : " | Tất cả kho"),
                    "Báo cáo giá trị tồn kho");

            String[] headers = {
                "STT", "Mã SKU", "Tên sản phẩm / Biến thể", "ĐVT", "Danh mục", "Thương hiệu",
                "Kho", "Tồn thực tế", "Đang giữ chỗ", "Khả dụng", "Đơn giá vốn (VNĐ)", "Giá trị tồn kho (VNĐ)"
            };
            rowIdx = writeTableHeaderRow(sheet, styles, rowIdx, headers);

            List<InventoryValuationRowResponse> rows = report.rows() != null ? report.rows() : List.of();
            for (int i = 0; i < rows.size(); i++) {
                InventoryValuationRowResponse item = rows.get(i);
                Row r = sheet.createRow(rowIdx++);
                String fullName = item.variantName() != null && !item.variantName().isBlank()
                        ? item.productName() + " (" + item.variantName() + ")"
                        : item.productName();
                setTextCell(r, 0, String.valueOf(i + 1), styles.centerText());
                setTextCell(r, 1, item.sku(), styles.centerText());
                setTextCell(r, 2, fullName, styles.leftText());
                setTextCell(r, 3, blank(item.unit()), styles.centerText());
                setTextCell(r, 4, blank(item.categoryName()), styles.leftText());
                setTextCell(r, 5, blank(item.brandName()), styles.leftText());
                setTextCell(r, 6, blank(item.warehouseCode()), styles.centerText());
                setDecimalCell(r, 7, item.onHandQty(), styles.qty());
                setDecimalCell(r, 8, item.reservedQty(), styles.qty());
                setDecimalCell(r, 9, item.availableQty(), styles.qty());
                setCurrencyCell(r, 10, item.unitCost(), styles.currency());
                setCurrencyCell(r, 11, item.totalStockValue(), styles.currency());
            }

            Row totalRow = sheet.createRow(rowIdx);
            setTextCell(totalRow, 0, "", styles.totalText());
            setTextCell(totalRow, 1, "", styles.totalText());
            setTextCell(totalRow, 2, "TỔNG CỘNG (" + report.totalSkuRows() + " dòng SKU)", styles.totalText());
            setTextCell(totalRow, 3, "", styles.totalText());
            setTextCell(totalRow, 4, "", styles.totalText());
            setTextCell(totalRow, 5, "", styles.totalText());
            setTextCell(totalRow, 6, "", styles.totalText());
            setDecimalCell(totalRow, 7, report.totalOnHandQty(), styles.totalCurrency());
            setDecimalCell(totalRow, 8, report.totalReservedQty(), styles.totalCurrency());
            setDecimalCell(totalRow, 9, report.totalAvailableQty(), styles.totalCurrency());
            setTextCell(totalRow, 10, "", styles.totalText());
            setCurrencyCell(totalRow, 11, report.totalInventoryValue(), styles.totalCurrency());

            autoSizeColumns(sheet, colCount);
            workbook.write(out);
            return new StatementDocument(
                    "bao-cao-dinh-gia-ton-kho-" + formatFileDate(report.asOfDate()) + ".xlsx",
                    out.toByteArray());
        } catch (IOException ex) {
            log.error("Failed to generate inventory valuation Excel export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    // ── PDF Generators (OpenPDF) ────────────────────────────────────────────

    public StatementDocument exportRevenuePdf(RevenueReportResponse report) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 26, 26, 24, 24);
            PdfWriter.getInstance(document, out);
            document.open();

            PdfFonts fonts = loadPdfFonts();
            addPdfHeader(document, fonts, "Báo cáo quản trị tài chính",
                    "BÁO CÁO DOANH THU VÀ LỢI NHUẬN GỘP",
                    "Kỳ báo cáo: Từ ngày " + formatDate(report.fromDate()) + " đến ngày " + formatDate(report.toDate())
                            + " | Nhóm theo: " + report.groupBy());

            PdfPTable table = new PdfPTable(new float[] {0.45f, 2.2f, 0.7f, 1.25f, 1.15f, 1.25f, 1.2f, 1.2f, 0.85f});
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            for (String h : List.of("STT", "Phân nhóm", "Số đơn", "Doanh thu gộp", "Giảm trừ",
                    "Doanh thu thuần", "Giá vốn", "Lợi nhuận gộp", "Biên LN (%)")) {
                table.addCell(pdfHeaderCell(h, fonts));
            }

            List<RevenueDimensionRowResponse> rows = report.rows() != null ? report.rows() : List.of();
            if (rows.isEmpty()) {
                PdfPCell empty = pdfBodyCell("Không có dữ liệu doanh thu trong kỳ.", fonts.normal(), Element.ALIGN_CENTER);
                empty.setColspan(9);
                table.addCell(empty);
            } else {
                for (int i = 0; i < rows.size(); i++) {
                    RevenueDimensionRowResponse row = rows.get(i);
                    table.addCell(pdfBodyCell(String.valueOf(i + 1), fonts.normal(), Element.ALIGN_CENTER));
                    table.addCell(pdfBodyCell(row.dimensionLabel(), fonts.normal(), Element.ALIGN_LEFT));
                    table.addCell(pdfBodyCell(String.valueOf(row.orderCount()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.grossRevenue()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.discountAmount()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.netRevenue()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.cogs()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.grossProfit()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(percentText(row.grossMarginPercent()), fonts.normal(), Element.ALIGN_RIGHT));
                }
            }
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_CENTER));
            table.addCell(pdfTotalCell("TỔNG CỘNG", fonts, Element.ALIGN_LEFT));
            table.addCell(pdfTotalCell(String.valueOf(report.totalOrders()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.grossRevenue()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.discountAmount()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.netRevenue()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.cogs()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.grossProfit()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(percentText(report.grossMarginPercent()), fonts, Element.ALIGN_RIGHT));

            document.add(table);
            addPdfSignatures(document, fonts);
            document.close();
            return new StatementDocument(
                    "bao-cao-doanh-thu-" + formatFileDate(report.fromDate()) + "-" + formatFileDate(report.toDate()) + ".pdf",
                    out.toByteArray());
        } catch (DocumentException | IOException ex) {
            log.error("Failed to generate revenue PDF export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    public StatementDocument exportPnlPdf(PnlReportResponse report) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 30, 30, 26, 26);
            PdfWriter.getInstance(document, out);
            document.open();

            PdfFonts fonts = loadPdfFonts();
            addPdfHeader(document, fonts, "Mẫu số B02-DNN\n(Ban hành theo TT 133/2016/TT-BTC)",
                    "BÁO CÁO KẾT QUẢ HOẠT ĐỘNG KINH DOANH",
                    "Kỳ này: " + formatDate(report.fromDate()) + " - " + formatDate(report.toDate())
                            + "  |  Kỳ trước: " + formatDate(report.previousFromDate()) + " - " + formatDate(report.previousToDate()));

            PdfPTable table = new PdfPTable(new float[] {0.65f, 2.7f, 1.25f, 1.25f, 0.9f, 0.9f});
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            for (String h : List.of("Mã số", "Chỉ tiêu", "Kỳ này (VNĐ)", "Kỳ trước (VNĐ)", "Thay đổi (%)", "Tỷ trọng (%)")) {
                table.addCell(pdfHeaderCell(h, fonts));
            }

            List<PnlLineItemResponse> lines = report.lines() != null ? report.lines() : List.of();
            for (PnlLineItemResponse line : lines) {
                boolean highlight = isPnlSummaryLine(line.lineCode());
                Font rowFont = highlight ? fonts.bold() : fonts.normal();
                if (highlight) {
                    table.addCell(pdfTotalCell(line.lineCode(), fonts, Element.ALIGN_CENTER));
                    table.addCell(pdfTotalCell(line.lineName(), fonts, Element.ALIGN_LEFT));
                    table.addCell(pdfTotalCell(money(line.currentPeriodAmount()), fonts, Element.ALIGN_RIGHT));
                    table.addCell(pdfTotalCell(money(line.previousPeriodAmount()), fonts, Element.ALIGN_RIGHT));
                    table.addCell(pdfTotalCell(line.changePercent() == null ? "—" : percentText(line.changePercent()), fonts, Element.ALIGN_RIGHT));
                    table.addCell(pdfTotalCell(percentText(line.revenueSharePercent()), fonts, Element.ALIGN_RIGHT));
                } else {
                    table.addCell(pdfBodyCell(line.lineCode(), rowFont, Element.ALIGN_CENTER));
                    table.addCell(pdfBodyCell(line.lineName(), rowFont, Element.ALIGN_LEFT));
                    table.addCell(pdfBodyCell(money(line.currentPeriodAmount()), rowFont, Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(line.previousPeriodAmount()), rowFont, Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(line.changePercent() == null ? "—" : percentText(line.changePercent()), rowFont, Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(percentText(line.revenueSharePercent()), rowFont, Element.ALIGN_RIGHT));
                }
            }

            document.add(table);

            Paragraph taxNote = new Paragraph(blank(report.taxNote()), fonts.small());
            taxNote.setSpacingBefore(8);
            document.add(taxNote);

            addPdfSignatures(document, fonts);
            document.close();
            return new StatementDocument(
                    "bao-cao-ket-qua-kinh-doanh-B02DNN-" + formatFileDate(report.fromDate()) + "-" + formatFileDate(report.toDate()) + ".pdf",
                    out.toByteArray());
        } catch (DocumentException | IOException ex) {
            log.error("Failed to generate P&L PDF export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    public StatementDocument exportDebtAgingPdf(DebtAgingReportResponse report) {
        boolean isAr = "AR".equalsIgnoreCase(report.agingType());
        String title = isAr
                ? "BÁO CÁO PHÂN TÍCH TUỔI NỢ PHẢI THU KHÁCH HÀNG (AR)"
                : "BÁO CÁO PHÂN TÍCH TUỔI NỢ PHẢI TRẢ NHÀ CUNG CẤP (AP)";

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 24, 24, 24, 24);
            PdfWriter.getInstance(document, out);
            document.open();

            PdfFonts fonts = loadPdfFonts();
            addPdfHeader(document, fonts, "Báo cáo phân tích tuổi nợ (" + report.agingType() + ")",
                    title, "Tính đến ngày: " + formatDate(report.asOfDate()));

            PdfPTable table = new PdfPTable(new float[] {0.4f, 0.9f, 1.9f, 0.65f, 1.15f, 1.15f, 1.15f, 1.15f, 1.15f, 1.25f});
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            for (String h : List.of("STT", "Mã", isAr ? "Khách hàng" : "Nhà cung cấp", "Số HĐ",
                    "Trong hạn", "1-30 ngày", "31-60 ngày", "61-90 ngày", ">90 ngày", "Tổng dư nợ")) {
                table.addCell(pdfHeaderCell(h, fonts));
            }

            List<DebtAgingPartnerRowResponse> rows = report.rows() != null ? report.rows() : List.of();
            if (rows.isEmpty()) {
                PdfPCell empty = pdfBodyCell("Không có công nợ tồn đọng tại ngày báo cáo.", fonts.normal(), Element.ALIGN_CENTER);
                empty.setColspan(10);
                table.addCell(empty);
            } else {
                for (int i = 0; i < rows.size(); i++) {
                    DebtAgingPartnerRowResponse row = rows.get(i);
                    table.addCell(pdfBodyCell(String.valueOf(i + 1), fonts.normal(), Element.ALIGN_CENTER));
                    table.addCell(pdfBodyCell(row.partnerCode(), fonts.normal(), Element.ALIGN_CENTER));
                    table.addCell(pdfBodyCell(row.partnerName(), fonts.normal(), Element.ALIGN_LEFT));
                    table.addCell(pdfBodyCell(String.valueOf(row.openInvoiceCount()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.currentAmount()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.overdue1To30()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.overdue31To60()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.overdue61To90()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.overdueOver90()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.totalRemaining()), fonts.bold(), Element.ALIGN_RIGHT));
                }
            }
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_CENTER));
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_CENTER));
            table.addCell(pdfTotalCell("TỔNG CỘNG (" + report.totalPartners() + " đối tác)", fonts, Element.ALIGN_LEFT));
            table.addCell(pdfTotalCell(String.valueOf(report.totalOpenInvoices()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.totalCurrentAmount()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.totalOverdue1To30()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.totalOverdue31To60()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.totalOverdue61To90()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.totalOverdueOver90()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.grandTotalRemaining()), fonts, Element.ALIGN_RIGHT));

            document.add(table);
            addPdfSignatures(document, fonts);
            document.close();
            return new StatementDocument(
                    "bao-cao-tuoi-no-" + report.agingType().toLowerCase(Locale.ROOT) + "-" + formatFileDate(report.asOfDate()) + ".pdf",
                    out.toByteArray());
        } catch (DocumentException | IOException ex) {
            log.error("Failed to generate debt aging PDF export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    public StatementDocument exportInventoryValuationPdf(InventoryValuationReportResponse report) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 24, 24, 24, 24);
            PdfWriter.getInstance(document, out);
            document.open();

            PdfFonts fonts = loadPdfFonts();
            addPdfHeader(document, fonts, "Báo cáo giá trị tồn kho",
                    "BÁO CÁO ĐỊNH GIÁ TỒN KHO THEO GIÁ VỐN",
                    "Ngày lập: " + formatDate(report.asOfDate())
                            + (report.warehouseCode() != null ? " | Kho: " + report.warehouseCode() : " | Tất cả kho"));

            PdfPTable table = new PdfPTable(new float[] {0.4f, 1.0f, 2.2f, 1.0f, 0.8f, 0.8f, 0.8f, 0.8f, 1.1f, 1.3f});
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            for (String h : List.of("STT", "SKU", "Tên hàng hóa", "Danh mục", "Kho",
                    "Tồn kho", "Giữ chỗ", "Khả dụng", "Giá vốn", "Giá trị tồn (VNĐ)")) {
                table.addCell(pdfHeaderCell(h, fonts));
            }

            List<InventoryValuationRowResponse> rows = report.rows() != null ? report.rows() : List.of();
            if (rows.isEmpty()) {
                PdfPCell empty = pdfBodyCell("Không có dữ liệu tồn kho phù hợp bộ lọc.", fonts.normal(), Element.ALIGN_CENTER);
                empty.setColspan(10);
                table.addCell(empty);
            } else {
                for (int i = 0; i < rows.size(); i++) {
                    InventoryValuationRowResponse row = rows.get(i);
                    String name = row.variantName() != null && !row.variantName().isBlank()
                            ? row.productName() + " (" + row.variantName() + ")"
                            : row.productName();
                    table.addCell(pdfBodyCell(String.valueOf(i + 1), fonts.normal(), Element.ALIGN_CENTER));
                    table.addCell(pdfBodyCell(row.sku(), fonts.normal(), Element.ALIGN_LEFT));
                    table.addCell(pdfBodyCell(name, fonts.normal(), Element.ALIGN_LEFT));
                    table.addCell(pdfBodyCell(blank(row.categoryName()), fonts.normal(), Element.ALIGN_LEFT));
                    table.addCell(pdfBodyCell(blank(row.warehouseCode()), fonts.normal(), Element.ALIGN_CENTER));
                    table.addCell(pdfBodyCell(qty(row.onHandQty()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(qty(row.reservedQty()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(qty(row.availableQty()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.unitCost()), fonts.normal(), Element.ALIGN_RIGHT));
                    table.addCell(pdfBodyCell(money(row.totalStockValue()), fonts.bold(), Element.ALIGN_RIGHT));
                }
            }
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_CENTER));
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_LEFT));
            table.addCell(pdfTotalCell("TỔNG CỘNG (" + report.totalSkuRows() + " SKU)", fonts, Element.ALIGN_LEFT));
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_LEFT));
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_CENTER));
            table.addCell(pdfTotalCell(qty(report.totalOnHandQty()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(qty(report.totalReservedQty()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(qty(report.totalAvailableQty()), fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell("", fonts, Element.ALIGN_RIGHT));
            table.addCell(pdfTotalCell(money(report.totalInventoryValue()), fonts, Element.ALIGN_RIGHT));

            document.add(table);
            addPdfSignatures(document, fonts);
            document.close();
            return new StatementDocument(
                    "bao-cao-dinh-gia-ton-kho-" + formatFileDate(report.asOfDate()) + ".pdf",
                    out.toByteArray());
        } catch (DocumentException | IOException ex) {
            log.error("Failed to generate inventory valuation PDF export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    // ── Excel Formatting Helpers ────────────────────────────────────────────

    private int writeExcelHeader(
            Sheet sheet,
            ExcelStyles styles,
            int colCount,
            String title,
            String subtitle,
            String formCodeNote) {
        int lastCol = Math.max(colCount - 1, 1);
        int midCol = Math.max(lastCol - 2, 1);

        Row r0 = sheet.createRow(0);
        setTextCell(r0, 0, StoreDocumentProfile.STORE_NAME, styles.company());
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, midCol));
        if (midCol + 1 <= lastCol) {
            setTextCell(r0, midCol + 1, formCodeNote, styles.rightBold());
            if (midCol + 1 < lastCol) {
                sheet.addMergedRegion(new CellRangeAddress(0, 0, midCol + 1, lastCol));
            }
        }

        Row r1 = sheet.createRow(1);
        setTextCell(r1, 0, StoreDocumentProfile.STORE_ADDRESS_AND_PHONES, styles.subtitle());
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, lastCol));

        Row r2 = sheet.createRow(2);
        r2.setHeightInPoints(24);
        setTextCell(r2, 0, title, styles.title());
        sheet.addMergedRegion(new CellRangeAddress(2, 2, 0, lastCol));

        Row r3 = sheet.createRow(3);
        setTextCell(r3, 0, subtitle, styles.subtitleCentered());
        sheet.addMergedRegion(new CellRangeAddress(3, 3, 0, lastCol));

        return 5; // Leave row 4 blank for clean spacing
    }

    private int writeTableHeaderRow(Sheet sheet, ExcelStyles styles, int rowIdx, String[] headers) {
        Row headerRow = sheet.createRow(rowIdx++);
        headerRow.setHeightInPoints(24);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(styles.tableHeader());
        }
        return rowIdx;
    }

    private void autoSizeColumns(Sheet sheet, int columnCount) {
        for (int i = 0; i < columnCount; i++) {
            try {
                sheet.autoSizeColumn(i);
                int width = sheet.getColumnWidth(i) + 900;
                sheet.setColumnWidth(i, Math.min(Math.max(width, 3000), 16000));
            } catch (Throwable ignored) {
                sheet.setColumnWidth(i, 5200);
            }
        }
    }

    private void setTextCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
        cell.setCellStyle(style);
    }

    private void setIntegerCell(Row row, int col, long value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private void setDecimalCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value.doubleValue() : 0.0);
        cell.setCellStyle(style);
    }

    private void setCurrencyCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value.doubleValue() : 0.0);
        cell.setCellStyle(style);
    }

    private ExcelStyles createExcelStyles(XSSFWorkbook workbook) {
        DataFormat dataFormat = workbook.createDataFormat();

        org.apache.poi.ss.usermodel.Font companyFont = workbook.createFont();
        companyFont.setBold(true);
        companyFont.setFontHeightInPoints((short) 11);
        companyFont.setColor(IndexedColors.DARK_BLUE.getIndex());

        org.apache.poi.ss.usermodel.Font titleFont = workbook.createFont();
        titleFont.setBold(true);
        titleFont.setFontHeightInPoints((short) 14);

        org.apache.poi.ss.usermodel.Font boldFont = workbook.createFont();
        boldFont.setBold(true);
        boldFont.setFontHeightInPoints((short) 10);

        org.apache.poi.ss.usermodel.Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerFont.setFontHeightInPoints((short) 10);
        headerFont.setColor(IndexedColors.WHITE.getIndex());

        org.apache.poi.ss.usermodel.Font normalFont = workbook.createFont();
        normalFont.setFontHeightInPoints((short) 10);

        CellStyle company = workbook.createCellStyle();
        company.setFont(companyFont);

        CellStyle rightBold = workbook.createCellStyle();
        rightBold.setFont(boldFont);
        rightBold.setAlignment(HorizontalAlignment.RIGHT);

        CellStyle title = workbook.createCellStyle();
        title.setFont(titleFont);
        title.setAlignment(HorizontalAlignment.CENTER);
        title.setVerticalAlignment(VerticalAlignment.CENTER);

        CellStyle subtitle = workbook.createCellStyle();
        subtitle.setFont(normalFont);

        CellStyle subtitleCentered = workbook.createCellStyle();
        subtitleCentered.setFont(normalFont);
        subtitleCentered.setAlignment(HorizontalAlignment.CENTER);

        CellStyle tableHeader = workbook.createCellStyle();
        tableHeader.setFont(headerFont);
        tableHeader.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        tableHeader.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        tableHeader.setAlignment(HorizontalAlignment.CENTER);
        tableHeader.setVerticalAlignment(VerticalAlignment.CENTER);
        tableHeader.setWrapText(true);
        applyBorders(tableHeader);

        CellStyle leftText = workbook.createCellStyle();
        leftText.setFont(normalFont);
        leftText.setAlignment(HorizontalAlignment.LEFT);
        leftText.setVerticalAlignment(VerticalAlignment.CENTER);
        applyBorders(leftText);

        CellStyle centerText = workbook.createCellStyle();
        centerText.setFont(normalFont);
        centerText.setAlignment(HorizontalAlignment.CENTER);
        centerText.setVerticalAlignment(VerticalAlignment.CENTER);
        applyBorders(centerText);

        CellStyle currency = workbook.createCellStyle();
        currency.setFont(normalFont);
        currency.setAlignment(HorizontalAlignment.RIGHT);
        currency.setVerticalAlignment(VerticalAlignment.CENTER);
        currency.setDataFormat(dataFormat.getFormat("#,##0"));
        applyBorders(currency);

        CellStyle qty = workbook.createCellStyle();
        qty.setFont(normalFont);
        qty.setAlignment(HorizontalAlignment.RIGHT);
        qty.setVerticalAlignment(VerticalAlignment.CENTER);
        qty.setDataFormat(dataFormat.getFormat("#,##0.##"));
        applyBorders(qty);

        CellStyle percent = workbook.createCellStyle();
        percent.setFont(normalFont);
        percent.setAlignment(HorizontalAlignment.RIGHT);
        percent.setVerticalAlignment(VerticalAlignment.CENTER);
        percent.setDataFormat(dataFormat.getFormat("0.00"));
        applyBorders(percent);

        CellStyle totalText = workbook.createCellStyle();
        totalText.setFont(boldFont);
        totalText.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        totalText.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        totalText.setAlignment(HorizontalAlignment.LEFT);
        totalText.setVerticalAlignment(VerticalAlignment.CENTER);
        applyBorders(totalText);

        CellStyle totalCenter = workbook.createCellStyle();
        totalCenter.setFont(boldFont);
        totalCenter.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        totalCenter.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        totalCenter.setAlignment(HorizontalAlignment.CENTER);
        totalCenter.setVerticalAlignment(VerticalAlignment.CENTER);
        applyBorders(totalCenter);

        CellStyle totalCurrency = workbook.createCellStyle();
        totalCurrency.setFont(boldFont);
        totalCurrency.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        totalCurrency.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        totalCurrency.setAlignment(HorizontalAlignment.RIGHT);
        totalCurrency.setVerticalAlignment(VerticalAlignment.CENTER);
        totalCurrency.setDataFormat(dataFormat.getFormat("#,##0"));
        applyBorders(totalCurrency);

        CellStyle totalPercent = workbook.createCellStyle();
        totalPercent.setFont(boldFont);
        totalPercent.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        totalPercent.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        totalPercent.setAlignment(HorizontalAlignment.RIGHT);
        totalPercent.setVerticalAlignment(VerticalAlignment.CENTER);
        totalPercent.setDataFormat(dataFormat.getFormat("0.00"));
        applyBorders(totalPercent);

        return new ExcelStyles(company, rightBold, title, subtitle, subtitleCentered, tableHeader,
                leftText, centerText, currency, qty, percent, totalText, totalCenter, totalCurrency, totalPercent);
    }

    private void applyBorders(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }

    // ── PDF Formatting Helpers ──────────────────────────────────────────────

    private void addPdfHeader(
            Document document,
            PdfFonts fonts,
            String rightMeta,
            String titleText,
            String subtitleText) throws DocumentException {
        PdfPTable header = new PdfPTable(new float[] {2.2f, 1.5f});
        header.setWidthPercentage(100);
        header.setSpacingAfter(8);

        PdfPCell leftCell = new PdfPCell();
        leftCell.setBorder(Rectangle.NO_BORDER);
        leftCell.addElement(new Paragraph(StoreDocumentProfile.STORE_NAME, fonts.bold()));
        leftCell.addElement(new Paragraph(StoreDocumentProfile.STORE_ADDRESS, fonts.small()));
        leftCell.addElement(new Paragraph("Điện thoại: " + StoreDocumentProfile.STORE_PHONES, fonts.small()));
        header.addCell(leftCell);

        PdfPCell rightCell = new PdfPCell();
        rightCell.setBorder(Rectangle.NO_BORDER);
        Paragraph rightPara = new Paragraph(rightMeta, fonts.smallBold());
        rightPara.setAlignment(Element.ALIGN_RIGHT);
        rightCell.addElement(rightPara);
        header.addCell(rightCell);

        document.add(header);

        Paragraph title = new Paragraph(titleText, fonts.title());
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingBefore(4);
        document.add(title);

        Paragraph subtitle = new Paragraph(subtitleText, fonts.small());
        subtitle.setAlignment(Element.ALIGN_CENTER);
        subtitle.setSpacingBefore(3);
        subtitle.setSpacingAfter(10);
        document.add(subtitle);
    }

    private void addPdfSignatures(Document document, PdfFonts fonts) throws DocumentException {
        LocalDate today = LocalDate.now(VIETNAM_ZONE);
        Paragraph dateLine = new Paragraph(
                "Ngày " + today.getDayOfMonth() + " tháng " + today.getMonthValue() + " năm " + today.getYear(),
                fonts.small());
        dateLine.setAlignment(Element.ALIGN_RIGHT);
        dateLine.setSpacingBefore(14);
        document.add(dateLine);

        PdfPTable signatures = new PdfPTable(3);
        signatures.setWidthPercentage(100);
        signatures.setSpacingBefore(8);
        for (String role : List.of("NGƯỜI LẬP BIỂU", "KẾ TOÁN TRƯỞNG", "GIÁM ĐỐC")) {
            PdfPCell cell = new PdfPCell();
            cell.setBorder(PdfPCell.NO_BORDER);
            cell.setMinimumHeight(65);
            Paragraph pRole = new Paragraph(role, fonts.bold());
            pRole.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(pRole);
            Paragraph hint = new Paragraph("(Ký, ghi rõ họ tên)", fonts.small());
            hint.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(hint);
            signatures.addCell(cell);
        }
        document.add(signatures);
    }

    private PdfPCell pdfHeaderCell(String value, PdfFonts fonts) {
        PdfPCell cell = new PdfPCell(new Phrase(blank(value), fonts.header()));
        cell.setBackgroundColor(HEADER_BLUE);
        cell.setBorderColor(BORDER_COLOR);
        cell.setPadding(5);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    private PdfPCell pdfBodyCell(String value, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(blank(value), font));
        cell.setBorderColor(BORDER_COLOR);
        cell.setPadding(4);
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    private PdfPCell pdfTotalCell(String value, PdfFonts fonts, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, fonts.bold()));
        cell.setBackgroundColor(SUBTOTAL_BLUE);
        cell.setBorderColor(BORDER_COLOR);
        cell.setPadding(5);
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    private PdfFonts loadPdfFonts() {
        try {
            BaseFont base = resolveBaseFont();
            return new PdfFonts(
                    new Font(base, 8.5f),
                    new Font(base, 8.5f, Font.BOLD),
                    new Font(base, 7.5f),
                    new Font(base, 7.5f, Font.BOLD),
                    new Font(base, 8.5f, Font.BOLD, Color.WHITE),
                    new Font(base, 13f, Font.BOLD, HEADER_BLUE));
        } catch (Exception ex) {
            log.error("Failed to load PDF fonts for report export", ex);
            throw new AppException(FinancialReportErrorCode.EXPORT_GENERATION_FAILED);
        }
    }

    private BaseFont resolveBaseFont() throws DocumentException, IOException {
        String configured = System.getenv("AQUASUITE_PDF_FONT_PATH");
        List<String> candidates = List.of(
                configured == null ? "" : configured,
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
                "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf",
                "C:\\Windows\\Fonts\\arial.ttf",
                "C:\\Windows\\Fonts\\tahoma.ttf",
                "C:\\Windows\\Fonts\\times.ttf");
        Optional<String> found = candidates.stream()
                .filter(p -> p != null && !p.isBlank())
                .filter(p -> new File(p).isFile())
                .findFirst();
        if (found.isPresent()) {
            return BaseFont.createFont(found.get(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        }
        log.warn("No TTF Vietnamese font found on disk; falling back to Helvetica for financial report PDF.");
        return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
    }

    private static String normalizeExportType(String type) {
        if (type == null || type.isBlank()) {
            throw new AppException(FinancialReportErrorCode.UNSUPPORTED_REPORT_TYPE, String.valueOf(type));
        }
        String normalized = type.trim().toUpperCase(Locale.ROOT);
        if (!List.of("REVENUE", "PNL", "AR_AGING", "AP_AGING", "INVENTORY").contains(normalized)) {
            throw new AppException(FinancialReportErrorCode.UNSUPPORTED_REPORT_TYPE, type);
        }
        return normalized;
    }

    private static boolean isPnlSummaryLine(String lineCode) {
        return List.of("10", "20", "30", "50").contains(lineCode);
    }

    private static String formatDate(LocalDate date) {
        return date == null ? "—" : VN_DATE.format(date);
    }

    private static String formatFileDate(LocalDate date) {
        return date == null ? "all" : FILE_DATE.format(date);
    }

    private static String money(BigDecimal value) {
        NumberFormat formatter = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        formatter.setMaximumFractionDigits(0);
        formatter.setMinimumFractionDigits(0);
        return formatter.format(value == null ? BigDecimal.ZERO : value);
    }

    private static String qty(BigDecimal value) {
        NumberFormat formatter = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        formatter.setMaximumFractionDigits(2);
        formatter.setMinimumFractionDigits(0);
        return formatter.format(value == null ? BigDecimal.ZERO : value);
    }

    private static String percentText(BigDecimal value) {
        if (value == null) {
            return "—";
        }
        return value.stripTrailingZeros().toPlainString() + "%";
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private record ExcelStyles(
            CellStyle company,
            CellStyle rightBold,
            CellStyle title,
            CellStyle subtitle,
            CellStyle subtitleCentered,
            CellStyle tableHeader,
            CellStyle leftText,
            CellStyle centerText,
            CellStyle currency,
            CellStyle qty,
            CellStyle percent,
            CellStyle totalText,
            CellStyle totalCenter,
            CellStyle totalCurrency,
            CellStyle totalPercent) {}

    private record PdfFonts(
            Font normal,
            Font bold,
            Font small,
            Font smallBold,
            Font header,
            Font title) {}
}
