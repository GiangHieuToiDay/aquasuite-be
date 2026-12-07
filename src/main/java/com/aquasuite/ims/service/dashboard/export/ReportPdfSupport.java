package com.aquasuite.ims.service.dashboard.export;

import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;

import java.awt.Color;
import java.io.File;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Helper dùng chung cho các báo cáo xuất PDF tiếng Việt có dấu dưới thương hiệu AquaSuite — Thám Vân Home.
 */
public final class ReportPdfSupport {
    public static final String BRAND_HEADER = "AQUASUITE — THÁM VÂN HOME";
    public static final String BRAND_TAGLINE = "Hệ thống quản lý cửa hàng thiết bị vệ sinh";
    public static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(VIETNAM_ZONE);

    public static final Color HEADER_BLUE = new Color(30, 64, 175);
    public static final Color LIGHT_BLUE = new Color(239, 246, 255);
    public static final Color ZEBRA_BG = new Color(248, 250, 252);
    public static final Color BORDER = new Color(203, 213, 225);

    private ReportPdfSupport() {}

    public static Fonts loadVietnameseFonts() {
        try {
            BaseFont base = BaseFont.createFont(resolveFontPath(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            return new Fonts(
                    new Font(base, 8.5f),
                    new Font(base, 8.5f, Font.BOLD),
                    new Font(base, 7.5f),
                    new Font(base, 7.5f, Font.BOLD),
                    new Font(base, 8.5f, Font.BOLD, Color.WHITE),
                    new Font(base, 11f, Font.BOLD, HEADER_BLUE),
                    new Font(base, 13.5f, Font.BOLD),
                    new Font(base, 15.5f, Font.BOLD, HEADER_BLUE));
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Cần font Unicode hỗ trợ tiếng Việt để xuất báo cáo PDF; hãy cấu hình AQUASUITE_PDF_FONT_PATH.",
                    exception);
        }
    }

    public static void addStoreHeader(
            Document document, Fonts fonts, String reportTitle, List<String> metaLines) throws DocumentException {
        Paragraph brand = new Paragraph(BRAND_HEADER, fonts.brand());
        brand.setAlignment(Element.ALIGN_CENTER);
        document.add(brand);

        Paragraph tagline = new Paragraph(BRAND_TAGLINE, fonts.small());
        tagline.setAlignment(Element.ALIGN_CENTER);
        document.add(tagline);

        Paragraph title = new Paragraph(reportTitle, fonts.title());
        title.setSpacingBefore(10);
        title.setAlignment(Element.ALIGN_CENTER);
        document.add(title);

        for (int i = 0; i < metaLines.size(); i++) {
            Paragraph meta = new Paragraph(metaLines.get(i), fonts.small());
            meta.setAlignment(Element.ALIGN_CENTER);
            if (i == metaLines.size() - 1) {
                meta.setSpacingAfter(10);
            }
            document.add(meta);
        }
    }

    public static void addSectionTitle(Document document, Fonts fonts, String text) throws DocumentException {
        Paragraph p = new Paragraph(text, fonts.section());
        p.setSpacingBefore(10);
        p.setSpacingAfter(4);
        document.add(p);
    }

    public static PdfPCell headerCell(String value, Fonts fonts) {
        PdfPCell cell = new PdfPCell(new Phrase(blank(value), fonts.header()));
        cell.setBackgroundColor(HEADER_BLUE);
        cell.setBorderColor(BORDER);
        cell.setPadding(4.5f);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    public static PdfPCell labelCell(String value, Fonts fonts) {
        PdfPCell cell = bodyCell(value, fonts.smallBold(), Element.ALIGN_LEFT, false);
        cell.setBackgroundColor(LIGHT_BLUE);
        return cell;
    }

    public static PdfPCell bodyCell(String value, Font font, int alignment, boolean shaded) {
        PdfPCell cell = new PdfPCell(new Phrase(blank(value), font));
        cell.setPadding(4f);
        cell.setBorderColor(BORDER);
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        if (shaded) {
            cell.setBackgroundColor(ZEBRA_BG);
        }
        return cell;
    }

    public static void addSignatureBlock(Document document, Fonts fonts) throws DocumentException {
        PdfPTable sig = new PdfPTable(new float[]{1f, 1f});
        sig.setWidthPercentage(100);
        sig.setSpacingBefore(16);

        PdfPCell left = new PdfPCell(new Phrase("Người lập báo cáo\n\n\n(Ký, ghi rõ họ tên)", fonts.small()));
        left.setBorder(PdfPCell.NO_BORDER);
        left.setHorizontalAlignment(Element.ALIGN_CENTER);

        PdfPCell right = new PdfPCell(new Phrase("Chủ cửa hàng Thám Vân Home\n\n\n(Ký, duyệt)", fonts.smallBold()));
        right.setBorder(PdfPCell.NO_BORDER);
        right.setHorizontalAlignment(Element.ALIGN_CENTER);

        sig.addCell(left);
        sig.addCell(right);
        document.add(sig);
    }

    public static String money(BigDecimal value) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        DecimalFormat df = new DecimalFormat("#,##0", symbols);
        return df.format(value == null ? BigDecimal.ZERO : value) + " đ";
    }

    public static String qty(BigDecimal value) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        DecimalFormat df = new DecimalFormat("#,##0.##", symbols);
        return df.format(value == null ? BigDecimal.ZERO : value);
    }

    public static String percent(BigDecimal value) {
        if (value == null) {
            return "—";
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        DecimalFormat df = new DecimalFormat("0.00", symbols);
        return df.format(value) + "%";
    }

    public static String formatDate(LocalDate date) {
        return date == null ? "—" : DATE_FORMAT.format(date);
    }

    public static String formatDateTime(OffsetDateTime time) {
        return time == null ? "—" : DATE_TIME_FORMAT.format(time);
    }

    public static String formatInstant(Instant time) {
        return time == null ? "—" : DATE_TIME_FORMAT.format(time);
    }

    public static String blank(String value) {
        return value == null || value.isBlank() ? "—" : value;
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

    public record Fonts(
            Font normal,
            Font bold,
            Font small,
            Font smallBold,
            Font header,
            Font section,
            Font title,
            Font brand) {}
}
