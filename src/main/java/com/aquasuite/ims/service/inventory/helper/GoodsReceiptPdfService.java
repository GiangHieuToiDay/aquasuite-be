package com.aquasuite.ims.service.inventory.helper;

import com.aquasuite.ims.dto.inventory.response.GoodsReceiptItemResponse;
import com.aquasuite.ims.dto.inventory.response.GoodsReceiptResponse;
import com.aquasuite.ims.service.inventory.GoodsReceiptService;
import com.aquasuite.ims.util.StoreDocumentProfile;
import com.aquasuite.ims.util.VietnameseMoneyTextUtils;
import lombok.RequiredArgsConstructor;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Sinh file PDF Phiếu nhập kho (Goods Receipt Note - GRN) tiếng Việt có dấu.
 * Thao tác chỉ đọc, không làm thay đổi tồn kho hay trạng thái phiếu.
 */
@Service
@RequiredArgsConstructor
public class GoodsReceiptPdfService {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(VIETNAM_ZONE);

    private static final Color HEADER_BLUE = new Color(30, 64, 175);
    private static final Color LIGHT_BLUE = new Color(239, 246, 255);
    private static final Color ZEBRA_BG = new Color(248, 250, 252);
    private static final Color BORDER = new Color(180, 190, 200);

    private final GoodsReceiptService goodsReceiptService;

    @Transactional(readOnly = true)
    public GoodsReceiptPdfDocument generate(UUID goodsReceiptId) {
        GoodsReceiptResponse receipt = goodsReceiptService.getDetail(goodsReceiptId);
        byte[] content = renderPdf(receipt);
        String safeCode = sanitizeFilenamePart(receipt.receiptCode());
        return new GoodsReceiptPdfDocument("phieu-nhap-kho-" + safeCode + ".pdf", content);
    }

    public byte[] renderPdf(GoodsReceiptResponse receipt) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Fonts fonts = loadVietnameseFonts();
            Document document = new Document(PageSize.A4, 30, 30, 28, 40);
            PdfWriter writer = PdfWriter.getInstance(document, output);

            String footerLeft = "Phiếu nhập kho: " + blank(receipt.receiptCode())
                    + (hasText(receipt.poCode()) ? "  |  PO: " + receipt.poCode() : "");
            writer.setPageEvent(new PdfPageEventHelper() {
                @Override
                public void onEndPage(PdfWriter w, Document d) {
                    ColumnText.showTextAligned(
                            w.getDirectContent(),
                            Element.ALIGN_LEFT,
                            new Phrase(footerLeft, fonts.small()),
                            d.left(),
                            22,
                            0);
                    ColumnText.showTextAligned(
                            w.getDirectContent(),
                            Element.ALIGN_RIGHT,
                            new Phrase("Trang " + w.getPageNumber(), fonts.small()),
                            d.right(),
                            22,
                            0);
                }
            });

            document.open();

            addStoreAndTitleHeader(document, receipt, fonts);
            addInfoSection(document, receipt, fonts);
            addItemsTable(document, receipt, fonts);
            addTotalsAndNoteSection(document, receipt, fonts);
            addSignatureBlock(document, receipt, fonts);

            document.close();
            return output.toByteArray();
        } catch (DocumentException exception) {
            throw new IllegalStateException("Không thể tạo file PDF phiếu nhập kho", exception);
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể đóng luồng xuất PDF phiếu nhập kho", exception);
        }
    }

    private void addStoreAndTitleHeader(Document document, GoodsReceiptResponse receipt, Fonts fonts)
            throws DocumentException {
        Paragraph storeName = new Paragraph(StoreDocumentProfile.STORE_NAME, fonts.brand());
        storeName.setAlignment(Element.ALIGN_CENTER);
        document.add(storeName);

        Paragraph storeContact = new Paragraph(StoreDocumentProfile.STORE_ADDRESS_AND_PHONES, fonts.small());
        storeContact.setAlignment(Element.ALIGN_CENTER);
        document.add(storeContact);

        Paragraph title = new Paragraph("PHIẾU NHẬP KHO", fonts.title());
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingBefore(10);
        document.add(title);

        String statusLabel = "CONFIRMED".equalsIgnoreCase(receipt.status())
                ? "Đã xác nhận"
                : blank(receipt.status());
        Paragraph meta = new Paragraph(
                "Số phiếu: " + blank(receipt.receiptCode())
                        + "   |   Ngày nhập: " + formatDate(receipt.receiptDate())
                        + "   |   Trạng thái: " + statusLabel,
                fonts.smallBold());
        meta.setAlignment(Element.ALIGN_CENTER);
        meta.setSpacingBefore(3);
        meta.setSpacingAfter(10);
        document.add(meta);
    }

    private void addInfoSection(Document document, GoodsReceiptResponse receipt, Fonts fonts)
            throws DocumentException {
        PdfPTable infoTable = new PdfPTable(new float[]{1.05f, 1.0f});
        infoTable.setWidthPercentage(100);
        infoTable.setSpacingAfter(10);

        PdfPCell supplierCell = new PdfPCell();
        supplierCell.setPadding(6);
        supplierCell.setBorderColor(BORDER);
        supplierCell.setBackgroundColor(LIGHT_BLUE);
        supplierCell.addElement(new Paragraph("THÔNG TIN NHÀ CUNG CẤP", fonts.smallBold()));
        supplierCell.addElement(new Paragraph("Tên NCC: " + blank(receipt.supplierName()), fonts.normalBold()));
        String codeAndTax = "Mã NCC: " + blank(receipt.supplierCode())
                + (hasText(receipt.supplierTaxCode()) ? "   |   MST: " + receipt.supplierTaxCode() : "");
        supplierCell.addElement(new Paragraph(codeAndTax, fonts.small()));
        supplierCell.addElement(new Paragraph("Điện thoại: " + blank(receipt.supplierPhone()), fonts.small()));
        supplierCell.addElement(new Paragraph("Địa chỉ: " + blank(receipt.supplierAddress()), fonts.small()));
        infoTable.addCell(supplierCell);

        PdfPCell receiptCell = new PdfPCell();
        receiptCell.setPadding(6);
        receiptCell.setBorderColor(BORDER);
        receiptCell.addElement(new Paragraph("THÔNG TIN CHỨNG TỪ & NHẬP KHO", fonts.smallBold()));
        receiptCell.addElement(new Paragraph("Đơn mua hàng (PO): " + blank(receipt.poCode()), fonts.normalBold()));
        receiptCell.addElement(new Paragraph("Số hóa đơn NCC: " + blank(receipt.supplierInvoiceNo()), fonts.small()));
        receiptCell.addElement(new Paragraph("Kho nhập hàng: " + blank(receipt.warehouseCode()), fonts.small()));
        String confirmer = hasText(receipt.confirmedByName())
                ? receipt.confirmedByName()
                : blank(receipt.createdByName());
        receiptCell.addElement(new Paragraph("Người lập / xác nhận: " + confirmer, fonts.small()));
        receiptCell.addElement(new Paragraph("Thời điểm xác nhận: " + formatDateTime(receipt.confirmedAt()), fonts.small()));
        infoTable.addCell(receiptCell);

        document.add(infoTable);
    }

    private void addItemsTable(Document document, GoodsReceiptResponse receipt, Fonts fonts)
            throws DocumentException {
        List<GoodsReceiptItemResponse> items = receipt.items() != null ? receipt.items() : List.of();

        PdfPTable table = new PdfPTable(new float[]{0.45f, 1.35f, 2.35f, 0.65f, 0.85f, 0.95f, 1.15f, 1.25f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        table.setSpacingAfter(8);

        for (String header : List.of(
                "STT", "Mã SKU", "Tên sản phẩm", "ĐVT", "SL đặt PO", "SL thực nhập", "Đơn giá", "Thành tiền")) {
            table.addCell(headerCell(header, fonts));
        }

        BigDecimal computedQty = BigDecimal.ZERO;
        BigDecimal computedTotal = BigDecimal.ZERO;

        if (items.isEmpty()) {
            PdfPCell empty = bodyCell("Không có dòng hàng hóa nào trong phiếu nhập kho.", fonts.small(), Element.ALIGN_CENTER, false);
            empty.setColspan(8);
            table.addCell(empty);
        } else {
            for (int i = 0; i < items.size(); i++) {
                GoodsReceiptItemResponse item = items.get(i);
                boolean shaded = i % 2 == 1;
                BigDecimal qty = item.quantity() != null ? item.quantity() : BigDecimal.ZERO;
                BigDecimal lineTotal = item.lineTotal() != null ? item.lineTotal() : BigDecimal.ZERO;
                computedQty = computedQty.add(qty);
                computedTotal = computedTotal.add(lineTotal);

                table.addCell(bodyCell(String.valueOf(i + 1), fonts.small(), Element.ALIGN_CENTER, shaded));
                table.addCell(bodyCell(blank(item.sku()), fonts.smallBold(), Element.ALIGN_LEFT, shaded));
                table.addCell(bodyCell(blank(item.productName()), fonts.small(), Element.ALIGN_LEFT, shaded));
                table.addCell(bodyCell(blank(item.unit()), fonts.small(), Element.ALIGN_CENTER, shaded));
                table.addCell(bodyCell(
                        item.orderedQty() != null ? formatQty(item.orderedQty()) : "—",
                        fonts.small(),
                        Element.ALIGN_RIGHT,
                        shaded));
                table.addCell(bodyCell(formatQty(qty), fonts.smallBold(), Element.ALIGN_RIGHT, shaded));
                table.addCell(bodyCell(formatMoney(item.unitCost()), fonts.small(), Element.ALIGN_RIGHT, shaded));
                table.addCell(bodyCell(formatMoney(lineTotal), fonts.smallBold(), Element.ALIGN_RIGHT, shaded));
            }
        }

        BigDecimal totalQty = receipt.totalQuantity() != null ? receipt.totalQuantity() : computedQty;
        BigDecimal totalAmount = receipt.totalAmount() != null ? receipt.totalAmount() : computedTotal;
        int itemCount = receipt.itemCount() != null ? receipt.itemCount() : items.size();

        PdfPCell totalLabelCell = bodyCell(
                "TỔNG CỘNG (" + itemCount + " mặt hàng)",
                fonts.smallBold(),
                Element.ALIGN_LEFT,
                false);
        totalLabelCell.setColspan(4);
        totalLabelCell.setBackgroundColor(LIGHT_BLUE);
        table.addCell(totalLabelCell);

        PdfPCell orderedSummaryCell = bodyCell("—", fonts.small(), Element.ALIGN_RIGHT, false);
        orderedSummaryCell.setBackgroundColor(LIGHT_BLUE);
        table.addCell(orderedSummaryCell);

        PdfPCell qtySummaryCell = bodyCell(formatQty(totalQty), fonts.smallBold(), Element.ALIGN_RIGHT, false);
        qtySummaryCell.setBackgroundColor(LIGHT_BLUE);
        table.addCell(qtySummaryCell);

        PdfPCell unitCostEmptyCell = bodyCell("", fonts.small(), Element.ALIGN_RIGHT, false);
        unitCostEmptyCell.setBackgroundColor(LIGHT_BLUE);
        table.addCell(unitCostEmptyCell);

        PdfPCell amountSummaryCell = bodyCell(formatMoney(totalAmount), fonts.smallBold(), Element.ALIGN_RIGHT, false);
        amountSummaryCell.setBackgroundColor(LIGHT_BLUE);
        table.addCell(amountSummaryCell);

        document.add(table);
    }

    private void addTotalsAndNoteSection(Document document, GoodsReceiptResponse receipt, Fonts fonts)
            throws DocumentException {
        List<GoodsReceiptItemResponse> items = receipt.items() != null ? receipt.items() : List.of();
        BigDecimal totalQty = receipt.totalQuantity() != null
                ? receipt.totalQuantity()
                : items.stream()
                        .map(GoodsReceiptItemResponse::quantity)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalAmount = receipt.totalAmount() != null ? receipt.totalAmount() : BigDecimal.ZERO;
        int itemCount = receipt.itemCount() != null ? receipt.itemCount() : items.size();

        Paragraph countSummary = new Paragraph(
                "Tổng số mặt hàng: " + itemCount + "   |   Tổng số lượng thực nhập: " + formatQty(totalQty),
                fonts.normal());
        document.add(countSummary);

        Paragraph totalMoney = new Paragraph(
                "Tổng giá trị nhập kho: " + formatMoney(totalAmount),
                fonts.section());
        totalMoney.setSpacingBefore(2);
        document.add(totalMoney);

        Paragraph amountInWords = new Paragraph(
                "Số tiền bằng chữ: " + VietnameseMoneyTextUtils.toVietnameseWords(totalAmount) + ".",
                fonts.normalBold());
        amountInWords.setSpacingBefore(2);
        document.add(amountInWords);

        if (hasText(receipt.note())) {
            Paragraph note = new Paragraph("Ghi chú: " + receipt.note().trim(), fonts.normal());
            note.setSpacingBefore(4);
            document.add(note);
        }
    }

    private void addSignatureBlock(Document document, GoodsReceiptResponse receipt, Fonts fonts)
            throws DocumentException {
        PdfPTable signatures = new PdfPTable(3);
        signatures.setWidthPercentage(100);
        signatures.setSpacingBefore(22);
        signatures.setKeepTogether(true);

        String createdName = hasText(receipt.createdByName()) ? receipt.createdByName() : "";
        String confirmedName = hasText(receipt.confirmedByName()) ? receipt.confirmedByName() : createdName;

        signatures.addCell(signatureCell("NGƯỜI LẬP PHIẾU", "(Ký, ghi rõ họ tên)", createdName, fonts));
        signatures.addCell(signatureCell("NGƯỜI GIAO HÀNG (NCC)", "(Ký, ghi rõ họ tên)", "", fonts));
        signatures.addCell(signatureCell("THỦ KHO / KẾ TOÁN", "(Ký, ghi rõ họ tên)", confirmedName, fonts));

        document.add(signatures);
    }

    private PdfPCell signatureCell(String role, String hint, String signerName, Fonts fonts) {
        PdfPCell cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setMinimumHeight(88);

        Paragraph rolePara = new Paragraph(role, fonts.smallBold());
        rolePara.setAlignment(Element.ALIGN_CENTER);
        cell.addElement(rolePara);

        Paragraph hintPara = new Paragraph(hint, fonts.small());
        hintPara.setAlignment(Element.ALIGN_CENTER);
        cell.addElement(hintPara);

        Paragraph spacer = new Paragraph("\n\n\n", fonts.small());
        cell.addElement(spacer);

        if (hasText(signerName)) {
            Paragraph namePara = new Paragraph(signerName, fonts.smallBold());
            namePara.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(namePara);
        }
        return cell;
    }

    private PdfPCell headerCell(String value, Fonts fonts) {
        PdfPCell cell = new PdfPCell(new Phrase(blank(value), fonts.header()));
        cell.setBackgroundColor(HEADER_BLUE);
        cell.setBorderColor(BORDER);
        cell.setPadding(5f);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    private PdfPCell bodyCell(String value, Font font, int alignment, boolean shaded) {
        PdfPCell cell = new PdfPCell(new Phrase(value != null ? value : "—", font));
        cell.setPadding(4.5f);
        cell.setBorderColor(BORDER);
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        if (shaded) {
            cell.setBackgroundColor(ZEBRA_BG);
        }
        return cell;
    }

    private static Fonts loadVietnameseFonts() {
        try {
            BaseFont base = BaseFont.createFont(resolveFontPath(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            return new Fonts(
                    new Font(base, 9f),
                    new Font(base, 9f, Font.BOLD),
                    new Font(base, 8f),
                    new Font(base, 8f, Font.BOLD),
                    new Font(base, 8f, Font.BOLD, Color.WHITE),
                    new Font(base, 10.5f, Font.BOLD, HEADER_BLUE),
                    new Font(base, 16f, Font.BOLD, HEADER_BLUE),
                    new Font(base, 13f, Font.BOLD));
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Cần font Unicode hỗ trợ tiếng Việt để xuất PDF phiếu nhập kho; hãy cấu hình AQUASUITE_PDF_FONT_PATH.",
                    exception);
        }
    }

    private static String resolveFontPath() {
        String configured = System.getenv("AQUASUITE_PDF_FONT_PATH");
        List<String> candidates = List.of(
                configured == null ? "" : configured,
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/usr/share/fonts/dejavu/DejaVuSans.ttf",
                "C:\\Windows\\Fonts\\arial.ttf",
                "C:\\Windows\\Fonts\\tahoma.ttf");
        return candidates.stream()
                .filter(path -> !path.isBlank())
                .filter(path -> new File(path).isFile())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Không tìm thấy font PDF hỗ trợ tiếng Việt; hãy cấu hình AQUASUITE_PDF_FONT_PATH."));
    }

    private static String formatMoney(BigDecimal value) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        DecimalFormat df = new DecimalFormat("#,##0", symbols);
        return df.format(value == null ? BigDecimal.ZERO : value) + " đ";
    }

    private static String formatQty(BigDecimal value) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        DecimalFormat df = new DecimalFormat("#,##0.##", symbols);
        return df.format(value == null ? BigDecimal.ZERO : value);
    }

    private static String formatDate(LocalDate date) {
        return date == null ? "—" : DATE_FORMAT.format(date);
    }

    private static String formatDateTime(OffsetDateTime value) {
        return value == null ? "—" : DATE_TIME_FORMAT.format(value);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String blank(String value) {
        return hasText(value) ? value.trim() : "—";
    }

    private static String sanitizeFilenamePart(String value) {
        if (!hasText(value)) {
            return "receipt";
        }
        return value.trim().replaceAll("[^a-zA-Z0-9_-]", "-");
    }

    public record GoodsReceiptPdfDocument(String filename, byte[] content) {}

    private record Fonts(
            Font normal,
            Font normalBold,
            Font small,
            Font smallBold,
            Font header,
            Font section,
            Font title,
            Font brand) {}
}
