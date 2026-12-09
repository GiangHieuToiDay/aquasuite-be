package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.util.StoreDocumentProfile;
import org.openpdf.text.Chunk;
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
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Sinh file PDF Đơn Đặt Hàng (PO) theo mẫu chuẩn thương hiệu Thám Vân Home.
 */
@Service
public class PurchaseOrderPdfService {

    private static final String BRAND_NAME = "THÁM VÂN HOME";
    private static final String BRAND_CITY = "Bắc Ninh";
    private static final String BRAND_TAX_CODE = "2301234567";
    private static final String BRAND_EMAIL = "contact@thamvanhome.vn";
    private static final String BRAND_WEBSITE = "www.thamvanhome.vn";

    private static final Color LOGO_BG = new Color(36, 40, 46);
    private static final Color TABLE_HEADER_BG = new Color(217, 217, 217);
    private static final Color TOTAL_HIGHLIGHT_BG = new Color(191, 191, 191);
    private static final Color BORDER_COLOR = new Color(100, 100, 100);

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public byte[] generatePdf(PurchaseOrderResponse po) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 42, 42, 32, 36);
            PdfWriter.getInstance(document, output);
            document.open();

            BaseFont baseFont = loadBaseFont();
            Fonts fonts = new Fonts(baseFont);

            addBrandHeader(document, fonts);
            addDateAndTitle(document, fonts, po);
            addRecipientSection(document, fonts, po);
            addBuyerInfoSection(document, fonts);
            addItemsSection(document, fonts, po);
            addNotesSection(document, fonts, po);
            addSignatureSection(document, fonts, po);

            document.close();
            return output.toByteArray();
        } catch (DocumentException exception) {
            throw new IllegalStateException("Unable to generate PO PDF", exception);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Unable to close PO PDF output", exception);
        }
    }

    private void addBrandHeader(Document document, Fonts fonts) throws DocumentException {
        PdfPTable headerTable = new PdfPTable(new float[]{1.25f, 3.15f});
        headerTable.setWidthPercentage(100);
        headerTable.setSpacingAfter(6);

        // Logo badge bên trái
        PdfPCell logoCell = new PdfPCell();
        logoCell.setBackgroundColor(LOGO_BG);
        logoCell.setBorder(Rectangle.NO_BORDER);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        logoCell.setPaddingTop(10);
        logoCell.setPaddingBottom(10);
        logoCell.setPaddingLeft(8);
        logoCell.setPaddingRight(8);

        Paragraph logoTop = new Paragraph("THÁM VÂN", fonts.logoTitle());
        logoTop.setAlignment(Element.ALIGN_CENTER);
        Paragraph logoSub = new Paragraph("H O M E", fonts.logoSub());
        logoSub.setAlignment(Element.ALIGN_CENTER);
        logoCell.addElement(logoTop);
        logoCell.addElement(logoSub);
        headerTable.addCell(logoCell);

        // Thông tin đơn vị bên phải
        PdfPCell infoCell = new PdfPCell();
        infoCell.setBorder(Rectangle.NO_BORDER);
        infoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        infoCell.setPaddingLeft(14);
        infoCell.setPaddingTop(2);
        infoCell.setPaddingBottom(2);

        Paragraph companyName = new Paragraph(BRAND_NAME, fonts.brandName());
        companyName.setSpacingAfter(2);
        infoCell.addElement(companyName);

        Paragraph line1 = new Paragraph(
                "Showroom: " + StoreDocumentProfile.STORE_ADDRESS + "  •  SĐT: " + StoreDocumentProfile.STORE_PHONES,
                fonts.headerMeta());
        line1.setLeading(12f);
        infoCell.addElement(line1);

        Paragraph line2 = new Paragraph(
                "Email: " + BRAND_EMAIL + "  •  Website: " + BRAND_WEBSITE,
                fonts.headerMeta());
        line2.setLeading(12f);
        infoCell.addElement(line2);

        headerTable.addCell(infoCell);
        document.add(headerTable);

        // Đường kẻ ngang phân cách header
        PdfPTable divider = new PdfPTable(1);
        divider.setWidthPercentage(100);
        divider.setSpacingAfter(10);
        PdfPCell lineCell = new PdfPCell(new Phrase(""));
        lineCell.setBorder(Rectangle.BOTTOM);
        lineCell.setBorderWidthBottom(1.2f);
        lineCell.setBorderColorBottom(Color.BLACK);
        lineCell.setFixedHeight(2f);
        divider.addCell(lineCell);
        document.add(divider);
    }

    private void addDateAndTitle(Document document, Fonts fonts, PurchaseOrderResponse po) throws DocumentException {
        LocalDate orderDate = po.getOrderDate() != null ? po.getOrderDate() : LocalDate.now();
        String dateText = String.format(
                "%s, ngày %02d tháng %02d năm %d",
                BRAND_CITY,
                orderDate.getDayOfMonth(),
                orderDate.getMonthValue(),
                orderDate.getYear());

        Paragraph datePara = new Paragraph(dateText, fonts.italic());
        datePara.setAlignment(Element.ALIGN_RIGHT);
        datePara.setSpacingAfter(8);
        document.add(datePara);

        Paragraph title = new Paragraph("ĐƠN ĐẶT HÀNG", fonts.docTitle());
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(3);
        document.add(title);

        StringBuilder sub = new StringBuilder("Số PO: ").append(safe(po.getPoCode()));
        if (po.getStatus() == PurchaseOrderStatus.DRAFT) {
            sub.append("  —  BẢN NHÁP (DRAFT)");
        }
        Paragraph subPara = new Paragraph(sub.toString(), fonts.smallItalic());
        subPara.setAlignment(Element.ALIGN_CENTER);
        subPara.setSpacingAfter(12);
        document.add(subPara);
    }

    private void addRecipientSection(Document document, Fonts fonts, PurchaseOrderResponse po) throws DocumentException {
        Paragraph recipient = new Paragraph();
        recipient.add(new Chunk("Kính gửi: ", fonts.bold()));
        recipient.add(new Chunk(safe(po.getSupplierName()), fonts.bold()));
        recipient.setSpacingAfter(2);
        document.add(recipient);

        if (hasText(po.getSupplierAddress())) {
            Paragraph addr = new Paragraph(po.getSupplierAddress().trim(), fonts.normal());
            addr.setSpacingAfter(2);
            document.add(addr);
        }

        if (hasText(po.getSupplierPhone()) || hasText(po.getSupplierTaxCode())) {
            StringBuilder contact = new StringBuilder();
            if (hasText(po.getSupplierPhone())) {
                contact.append("Điện thoại: ").append(po.getSupplierPhone().trim());
            }
            if (hasText(po.getSupplierTaxCode())) {
                if (!contact.isEmpty()) {
                    contact.append("   •   ");
                }
                contact.append("MST: ").append(po.getSupplierTaxCode().trim());
            }
            Paragraph contactPara = new Paragraph(contact.toString(), fonts.normal());
            contactPara.setSpacingAfter(2);
            document.add(contactPara);
        }
    }

    private void addBuyerInfoSection(Document document, Fonts fonts) throws DocumentException {
        Paragraph sec1 = new Paragraph("1. THÔNG TIN BÊN ĐẶT HÀNG", fonts.sectionTitle());
        sec1.setSpacingBefore(10);
        sec1.setSpacingAfter(4);
        document.add(sec1);

        Paragraph company = new Paragraph();
        company.add(new Chunk("Tên đơn vị: ", fonts.bold()));
        company.add(new Chunk(BRAND_NAME, fonts.normal()));
        company.setSpacingAfter(2);
        document.add(company);

        Paragraph address = new Paragraph();
        address.add(new Chunk("Địa chỉ: ", fonts.bold()));
        address.add(new Chunk(StoreDocumentProfile.STORE_ADDRESS, fonts.normal()));
        address.setSpacingAfter(2);
        document.add(address);

        PdfPTable taxPhoneRow = new PdfPTable(new float[]{1f, 1.2f});
        taxPhoneRow.setWidthPercentage(100);
        taxPhoneRow.setSpacingAfter(4);

        Paragraph taxPara = new Paragraph();
        taxPara.add(new Chunk("Mã số thuế: ", fonts.bold()));
        taxPara.add(new Chunk(BRAND_TAX_CODE, fonts.normal()));
        PdfPCell taxCell = new PdfPCell(taxPara);
        taxCell.setBorder(Rectangle.NO_BORDER);
        taxCell.setPadding(0);
        taxPhoneRow.addCell(taxCell);

        Paragraph phonePara = new Paragraph();
        phonePara.add(new Chunk("Điện thoại: ", fonts.bold()));
        phonePara.add(new Chunk(StoreDocumentProfile.STORE_PHONES, fonts.normal()));
        PdfPCell phoneCell = new PdfPCell(phonePara);
        phoneCell.setBorder(Rectangle.NO_BORDER);
        phoneCell.setPadding(0);
        taxPhoneRow.addCell(phoneCell);

        document.add(taxPhoneRow);
    }

    private void addItemsSection(Document document, Fonts fonts, PurchaseOrderResponse po) throws DocumentException {
        Paragraph sec2 = new Paragraph("2. CHỦNG LOẠI – SỐ LƯỢNG – ĐƠN GIÁ", fonts.sectionTitle());
        sec2.setSpacingBefore(8);
        sec2.setSpacingAfter(3);
        document.add(sec2);

        Paragraph intro = new Paragraph(BRAND_NAME + " đặt hàng chi tiết như sau:", fonts.normal());
        intro.setSpacingAfter(6);
        document.add(intro);

        PdfPTable table = new PdfPTable(new float[]{0.6f, 3.6f, 0.9f, 0.9f, 1.5f, 1.7f, 1.3f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);

        addTableHeader(table, "STT", fonts.tableHeader());
        addTableHeader(table, "TÊN SẢN PHẨM", fonts.tableHeader());
        addTableHeader(table, "SL", fonts.tableHeader());
        addTableHeader(table, "ĐVT", fonts.tableHeader());
        addTableHeader(table, "ĐƠN GIÁ\n(VNĐ)", fonts.tableHeader());
        addTableHeader(table, "THÀNH TIỀN\n(VNĐ)", fonts.tableHeader());
        addTableHeader(table, "GHI CHÚ", fonts.tableHeader());

        int idx = 1;
        if (po.getItems() != null && !po.getItems().isEmpty()) {
            for (PurchaseOrderItemResponse item : po.getItems()) {
                table.addCell(bodyCell(String.valueOf(idx++), fonts.normal(), Element.ALIGN_CENTER, null));

                StringBuilder nameText = new StringBuilder(safe(item.getProductName()));
                if (hasText(item.getSku())) {
                    nameText.append("\nSKU: ").append(item.getSku().trim());
                }
                table.addCell(bodyCell(nameText.toString(), fonts.normal(), Element.ALIGN_LEFT, null));
                table.addCell(bodyCell(formatQty(item.getQuantity()), fonts.normal(), Element.ALIGN_CENTER, null));
                table.addCell(bodyCell(safe(item.getUnit()), fonts.normal(), Element.ALIGN_CENTER, null));
                table.addCell(bodyCell(formatMoneyNullable(item.getUnitCost()), fonts.normal(), Element.ALIGN_RIGHT, null));
                table.addCell(bodyCell(formatMoneyNullable(item.getLineTotal()), fonts.normal(), Element.ALIGN_RIGHT, null));
                table.addCell(bodyCell("", fonts.normal(), Element.ALIGN_LEFT, null));
            }
        } else {
            PdfPCell emptyCell = new PdfPCell(new Phrase("Chưa có sản phẩm trong đơn đặt hàng", fonts.smallItalic()));
            emptyCell.setColspan(7);
            emptyCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            emptyCell.setPadding(8);
            emptyCell.setBorderColor(BORDER_COLOR);
            table.addCell(emptyCell);
        }

        // Hàng TỔNG CỘNG
        PdfPCell subLabel = bodyCell("TỔNG CỘNG", fonts.bold(), Element.ALIGN_CENTER, null);
        subLabel.setColspan(5);
        subLabel.setPadding(5);
        table.addCell(subLabel);

        PdfPCell subVal = bodyCell(formatMoney(po.getTotalAmount()), fonts.bold(), Element.ALIGN_RIGHT, null);
        subVal.setPadding(5);
        table.addCell(subVal);

        PdfPCell subEmpty = bodyCell("", fonts.normal(), Element.ALIGN_LEFT, null);
        table.addCell(subEmpty);

        // Hàng TỔNG THANH TOÁN (nền xám nổi bật giống mẫu)
        PdfPCell grandLabel = bodyCell("TỔNG THANH TOÁN", fonts.bold(), Element.ALIGN_CENTER, TOTAL_HIGHLIGHT_BG);
        grandLabel.setColspan(5);
        grandLabel.setPadding(6);
        table.addCell(grandLabel);

        PdfPCell grandVal = bodyCell(formatMoney(po.getTotalAmount()), fonts.bold(), Element.ALIGN_RIGHT, TOTAL_HIGHLIGHT_BG);
        grandVal.setPadding(6);
        table.addCell(grandVal);

        PdfPCell grandEmpty = bodyCell("", fonts.normal(), Element.ALIGN_LEFT, TOTAL_HIGHLIGHT_BG);
        table.addCell(grandEmpty);

        document.add(table);
    }

    private void addNotesSection(Document document, Fonts fonts, PurchaseOrderResponse po) throws DocumentException {
        Paragraph noteHeading = new Paragraph("Ghi chú:", fonts.noteHeading());
        noteHeading.setSpacingBefore(10);
        noteHeading.setSpacingAfter(4);
        document.add(noteHeading);

        if (hasText(po.getNote())) {
            addBullet(document, fonts, po.getNote().trim());
        }
        if (po.getExpectedDate() != null) {
            addBullet(document, fonts, "Ngày giao hàng dự kiến: " + DATE_FORMAT.format(po.getExpectedDate()));
        }
        String warehouse = hasText(po.getWarehouseCode()) ? po.getWarehouseCode().trim() : "WH_MAIN";
        addBullet(
                document,
                fonts,
                "Hàng được giao tại kho " + BRAND_NAME + " (Mã kho: " + warehouse + "), " + StoreDocumentProfile.STORE_ADDRESS);
    }

    private void addBullet(Document document, Fonts fonts, String text) throws DocumentException {
        Paragraph p = new Paragraph("-   " + text, fonts.small());
        p.setIndentationLeft(12);
        p.setSpacingAfter(2);
        document.add(p);
    }

    private void addSignatureSection(Document document, Fonts fonts, PurchaseOrderResponse po) throws DocumentException {
        PdfPTable signTable = new PdfPTable(new float[]{1.15f, 1.0f});
        signTable.setWidthPercentage(100);
        signTable.setSpacingBefore(22);
        signTable.setKeepTogether(true);

        PdfPCell leftSpacer = new PdfPCell(new Phrase(""));
        leftSpacer.setBorder(Rectangle.NO_BORDER);
        signTable.addCell(leftSpacer);

        PdfPCell rightSign = new PdfPCell();
        rightSign.setBorder(Rectangle.NO_BORDER);
        rightSign.setHorizontalAlignment(Element.ALIGN_CENTER);

        Paragraph org = new Paragraph(BRAND_NAME, fonts.bold());
        org.setAlignment(Element.ALIGN_CENTER);
        rightSign.addElement(org);

        Paragraph role = new Paragraph("Người lập đơn", fonts.normal());
        role.setAlignment(Element.ALIGN_CENTER);
        role.setSpacingAfter(42);
        rightSign.addElement(role);

        String signer = hasText(po.getCreatedByName()) ? po.getCreatedByName().trim() : "";
        Paragraph signerPara = new Paragraph(signer, fonts.bold());
        signerPara.setAlignment(Element.ALIGN_CENTER);
        rightSign.addElement(signerPara);

        signTable.addCell(rightSign);
        document.add(signTable);
    }

    private void addTableHeader(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(TABLE_HEADER_BG);
        cell.setBorderColor(BORDER_COLOR);
        cell.setBorderWidth(0.6f);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(6f);
        table.addCell(cell);
    }

    private PdfPCell bodyCell(String text, Font font, int alignment, Color bg) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setBorderColor(BORDER_COLOR);
        cell.setBorderWidth(0.6f);
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(5f);
        if (bg != null) {
            cell.setBackgroundColor(bg);
        }
        return cell;
    }

    private BaseFont loadBaseFont() {
        try {
            return BaseFont.createFont(resolveFontPath(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Cần font Unicode hỗ trợ tiếng Việt để xuất PDF PO; hãy cấu hình AQUASUITE_PDF_FONT_PATH.",
                    exception);
        }
    }

    private static String resolveFontPath() {
        String configured = System.getenv("AQUASUITE_PDF_FONT_PATH");
        List<String> candidates = List.of(
                configured == null ? "" : configured,
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/usr/share/fonts/dejavu/DejaVuSans.ttf",
                "C:\\Windows\\Fonts\\times.ttf",
                "C:\\Windows\\Fonts\\arial.ttf",
                "C:\\Windows\\Fonts\\tahoma.ttf");
        return candidates.stream()
                .filter(path -> !path.isBlank())
                .filter(path -> new File(path).isFile())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Không tìm thấy font PDF hỗ trợ tiếng Việt; hãy cấu hình AQUASUITE_PDF_FONT_PATH."));
    }

    private String formatMoney(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        DecimalFormat df = new DecimalFormat("#,##0", symbols);
        return df.format(amount == null ? BigDecimal.ZERO : amount);
    }

    private String formatMoneyNullable(BigDecimal amount) {
        if (amount == null) {
            return "—";
        }
        return formatMoney(amount);
    }

    private String formatQty(BigDecimal qty) {
        if (qty == null) {
            return "0";
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        DecimalFormat df = new DecimalFormat("#,##0.##", symbols);
        return df.format(qty);
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "—" : value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static final class Fonts {
        private final Font normal;
        private final Font bold;
        private final Font italic;
        private final Font small;
        private final Font smallItalic;
        private final Font brandName;
        private final Font headerMeta;
        private final Font logoTitle;
        private final Font logoSub;
        private final Font docTitle;
        private final Font sectionTitle;
        private final Font tableHeader;
        private final Font noteHeading;

        private Fonts(BaseFont base) {
            this.normal = new Font(base, 10f, Font.NORMAL);
            this.bold = new Font(base, 10f, Font.BOLD);
            this.italic = new Font(base, 10f, Font.ITALIC);
            this.small = new Font(base, 9.5f, Font.NORMAL);
            this.smallItalic = new Font(base, 9f, Font.ITALIC, new Color(75, 85, 99));
            this.brandName = new Font(base, 14f, Font.BOLD);
            this.headerMeta = new Font(base, 8.5f, Font.ITALIC);
            this.logoTitle = new Font(base, 13.5f, Font.BOLD, Color.WHITE);
            this.logoSub = new Font(base, 8f, Font.BOLD, new Color(226, 232, 240));
            this.docTitle = new Font(base, 15f, Font.BOLD);
            this.sectionTitle = new Font(base, 10.5f, Font.BOLD);
            this.tableHeader = new Font(base, 9.5f, Font.BOLD);
            this.noteHeading = new Font(base, 10f, Font.BOLD | Font.ITALIC | Font.UNDERLINE);
        }

        private Font normal() { return normal; }
        private Font bold() { return bold; }
        private Font italic() { return italic; }
        private Font small() { return small; }
        private Font smallItalic() { return smallItalic; }
        private Font brandName() { return brandName; }
        private Font headerMeta() { return headerMeta; }
        private Font logoTitle() { return logoTitle; }
        private Font logoSub() { return logoSub; }
        private Font docTitle() { return docTitle; }
        private Font sectionTitle() { return sectionTitle; }
        private Font tableHeader() { return tableHeader; }
        private Font noteHeading() { return noteHeading; }
    }
}
