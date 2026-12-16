package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierFinanceProfile;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.aquasuite.ims.util.StoreDocumentProfile;
import com.aquasuite.ims.util.VietnameseMoneyTextUtils;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Sinh file PDF Biên bản đối chiếu và xác nhận công nợ phải trả Nhà cung cấp (AP Reconciliation Minutes).
 */
@Service
public class SupplierReconciliationPdfService {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(VIETNAM_ZONE);
    private static final Color HEADER_BLUE = new Color(30, 64, 175);
    private static final Color LIGHT_BLUE = new Color(239, 246, 255);
    private static final Color BORDER = new Color(148, 163, 184);

    public StatementDocument generate(
            Supplier supplier,
            SupplierFinanceProfile profile,
            List<SupplierInvoice> allConfirmedInvoices,
            List<PaymentVoucher> paidVouchers,
            Map<UUID, List<SupplierPaymentAllocation>> allocationsByVoucher,
            LocalDate from,
            LocalDate to) {
        LocalDate periodTo = to != null ? to : LocalDate.now(VIETNAM_ZONE);
        LocalDate periodFrom = from != null ? from : periodTo.withDayOfMonth(1);

        List<SupplierInvoice> safeInvoices = allConfirmedInvoices != null ? allConfirmedInvoices : List.of();
        List<PaymentVoucher> safeVouchers = paidVouchers != null ? paidVouchers : List.of();
        Map<UUID, List<SupplierPaymentAllocation>> safeAllocs =
                allocationsByVoucher != null ? allocationsByVoucher : Map.of();

        BigDecimal openingInvoiced = BigDecimal.ZERO;
        BigDecimal periodInvoiced = BigDecimal.ZERO;
        for (SupplierInvoice inv : safeInvoices) {
            LocalDate invDate = inv.getInvoiceDate();
            if (invDate == null) {
                continue;
            }
            if (invDate.isBefore(periodFrom)) {
                openingInvoiced = openingInvoiced.add(nvl(inv.getTotalAmount()));
            } else if (!invDate.isAfter(periodTo)) {
                periodInvoiced = periodInvoiced.add(nvl(inv.getTotalAmount()));
            }
        }

        BigDecimal openingPaid = BigDecimal.ZERO;
        BigDecimal periodPaid = BigDecimal.ZERO;
        for (PaymentVoucher voucher : safeVouchers) {
            LocalDate vDate = voucher.getVoucherDate();
            if (vDate == null) {
                continue;
            }
            BigDecimal settled = settledAmountOf(voucher, safeAllocs.get(voucher.getVoucherId()));
            if (vDate.isBefore(periodFrom)) {
                openingPaid = openingPaid.add(settled);
            } else if (!vDate.isAfter(periodTo)) {
                periodPaid = periodPaid.add(settled);
            }
        }

        BigDecimal openingBalance = openingInvoiced.subtract(openingPaid);
        BigDecimal closingBalance = openingBalance.add(periodInvoiced).subtract(periodPaid);

        List<SupplierInvoice> inPeriodInvoices = safeInvoices.stream()
                .filter(inv -> inv.getInvoiceDate() != null
                        && !inv.getInvoiceDate().isBefore(periodFrom)
                        && !inv.getInvoiceDate().isAfter(periodTo))
                .sorted(Comparator.comparing(SupplierInvoice::getInvoiceDate)
                        .thenComparing(SupplierInvoice::getSystemInvoiceCode))
                .toList();

        List<PaymentVoucher> inPeriodVouchers = safeVouchers.stream()
                .filter(v -> v.getVoucherDate() != null
                        && !v.getVoucherDate().isBefore(periodFrom)
                        && !v.getVoucherDate().isAfter(periodTo))
                .sorted(Comparator.comparing(PaymentVoucher::getVoucherDate)
                        .thenComparing(PaymentVoucher::getVoucherCode))
                .toList();

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 32, 32, 28, 28);
            PdfWriter.getInstance(document, output);
            document.open();

            Fonts fonts = fonts();
            addNationalHeader(document, periodFrom, periodTo, fonts);
            addPartiesSection(document, supplier, profile, fonts);
            addSummarySection(document, openingBalance, periodInvoiced, periodPaid, closingBalance, fonts);
            addInvoiceTable(document, inPeriodInvoices, fonts);
            addVoucherTable(document, inPeriodVouchers, safeAllocs, fonts);
            addLegalConfirmationAndSignatures(document, periodTo, fonts);

            document.close();
            String safeCode = sanitizeFilenamePart(supplier.getSupplierCode());
            return new StatementDocument("bien-ban-doi-chieu-cong-no-ncc-" + safeCode + ".pdf", output.toByteArray());
        } catch (DocumentException exception) {
            throw new IllegalStateException("Không thể tạo file PDF biên bản đối chiếu công nợ nhà cung cấp", exception);
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể đóng luồng xuất PDF biên bản đối chiếu công nợ nhà cung cấp", exception);
        }
    }

    private BigDecimal settledAmountOf(PaymentVoucher voucher, List<SupplierPaymentAllocation> allocs) {
        if (allocs != null && !allocs.isEmpty()) {
            return allocs.stream()
                    .map(a -> nvl(a.getAllocatedAmount()).add(nvl(a.getDiscountAmount())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        return nvl(voucher.getAmount()).add(nvl(voucher.getPaymentDiscountAmount()));
    }

    private void addNationalHeader(Document document, LocalDate from, LocalDate to, Fonts fonts) throws DocumentException {
        Paragraph motto = new Paragraph("CỘNG HÒA XÃ HỘI CHỦ NGHĨA VIỆT NAM", fonts.bold());
        motto.setAlignment(Element.ALIGN_CENTER);
        document.add(motto);

        Paragraph subMotto = new Paragraph("Độc lập - Tự do - Hạnh phúc", fonts.bold());
        subMotto.setAlignment(Element.ALIGN_CENTER);
        document.add(subMotto);

        Paragraph divider = new Paragraph("-------------------", fonts.small());
        divider.setAlignment(Element.ALIGN_CENTER);
        document.add(divider);

        Paragraph title = new Paragraph("BIÊN BẢN ĐỐI CHIẾU VÀ XÁC NHẬN CÔNG NỢ PHẢI TRẢ", fonts.title());
        title.setSpacingBefore(10);
        title.setAlignment(Element.ALIGN_CENTER);
        document.add(title);

        Paragraph period = new Paragraph(
                "Kỳ đối chiếu: Từ ngày " + formatDate(from) + " đến ngày " + formatDate(to),
                fonts.smallBold());
        period.setAlignment(Element.ALIGN_CENTER);
        period.setSpacingBefore(3);
        document.add(period);

        Paragraph generatedAt = new Paragraph("Ngày lập biên bản: " + DATE_TIME_FORMAT.format(Instant.now()), fonts.small());
        generatedAt.setAlignment(Element.ALIGN_CENTER);
        generatedAt.setSpacingAfter(10);
        document.add(generatedAt);
    }

    private void addPartiesSection(
            Document document,
            Supplier supplier,
            SupplierFinanceProfile profile,
            Fonts fonts) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{1.0f, 1.0f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(10);

        PdfPCell partyA = new PdfPCell();
        partyA.setPadding(6);
        partyA.setBorderColor(BORDER);
        partyA.setBackgroundColor(LIGHT_BLUE);
        partyA.addElement(new Paragraph("BÊN MUA (BÊN A): " + StoreDocumentProfile.STORE_NAME, fonts.smallBold()));
        partyA.addElement(new Paragraph("Địa chỉ: " + StoreDocumentProfile.STORE_ADDRESS, fonts.small()));
        partyA.addElement(new Paragraph("Điện thoại: " + StoreDocumentProfile.STORE_PHONES, fonts.small()));
        partyA.addElement(new Paragraph("Bộ phận phụ trách: Kế toán & Mua hàng (TK 331)", fonts.small()));
        table.addCell(partyA);

        PdfPCell partyB = new PdfPCell();
        partyB.setPadding(6);
        partyB.setBorderColor(BORDER);
        partyB.addElement(new Paragraph("BÊN BÁN / NHÀ CUNG CẤP (BÊN B): " + blank(supplier.getSupplierName()), fonts.smallBold()));
        partyB.addElement(new Paragraph("Mã NCC: " + blank(supplier.getSupplierCode()) + " | MST: " + blank(supplier.getTaxCode()), fonts.small()));
        partyB.addElement(new Paragraph("Địa chỉ: " + blank(supplier.getAddress()), fonts.small()));
        String bankInfo = profile != null && profile.getBankAccountNo() != null && !profile.getBankAccountNo().isBlank()
                ? profile.getBankAccountNo() + " - " + blank(profile.getBankName())
                : "Chưa cập nhật";
        partyB.addElement(new Paragraph("STK ngân hàng: " + bankInfo, fonts.small()));
        table.addCell(partyB);

        document.add(table);
    }

    private void addSummarySection(
            Document document,
            BigDecimal openingBalance,
            BigDecimal periodInvoiced,
            BigDecimal periodPaid,
            BigDecimal closingBalance,
            Fonts fonts) throws DocumentException {
        sectionTitle(document, "TỔNG HỢP CÔNG NỢ PHẢI TRẢ TRONG KỲ", fonts);

        PdfPTable summary = new PdfPTable(new float[]{2.8f, 1.4f});
        summary.setWidthPercentage(100);
        summary.setSpacingAfter(8);

        summary.addCell(summaryLabel("1. Số dư nợ phải trả đầu kỳ", fonts.normal()));
        summary.addCell(summaryValue(money(openingBalance), fonts.normal()));

        summary.addCell(summaryLabel("2. Phát sinh tăng trong kỳ (Tổng giá trị hóa đơn NCC đã xác nhận)", fonts.normal()));
        summary.addCell(summaryValue(money(periodInvoiced), fonts.normal()));

        summary.addCell(summaryLabel("3. Phát sinh giảm trong kỳ (Đã thanh toán / Chiết khấu thanh toán)", fonts.normal()));
        summary.addCell(summaryValue(money(periodPaid), fonts.normal()));

        summary.addCell(summaryLabel("4. SỐ DƯ NỢ PHẢI TRẢ CUỐI KỲ", fonts.bold()));
        summary.addCell(summaryValue(money(closingBalance), fonts.bold()));

        PdfPCell wordsCell = new PdfPCell(new Phrase(
                "Số tiền bằng chữ: " + VietnameseMoneyTextUtils.toVietnameseWords(closingBalance),
                fonts.smallBold()));
        wordsCell.setColspan(2);
        wordsCell.setPadding(5);
        wordsCell.setBorderColor(BORDER);
        wordsCell.setBackgroundColor(LIGHT_BLUE);
        summary.addCell(wordsCell);

        document.add(summary);
    }

    private void addInvoiceTable(Document document, List<SupplierInvoice> invoices, Fonts fonts) throws DocumentException {
        sectionTitle(document, "I. CHI TIẾT HÓA ĐƠN NHÀ CUNG CẤP PHÁT SINH TRONG KỲ", fonts);
        PdfPTable table = new PdfPTable(new float[]{0.45f, 1.25f, 1.25f, 0.9f, 0.9f, 1.1f, 1.15f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);

        for (String header : List.of("STT", "Mã HĐ hệ thống", "Số HĐ NCC", "Ngày HĐ", "Hạn TT", "Tổng tiền", "Còn nợ")) {
            table.addCell(headerCell(header, fonts));
        }

        if (invoices.isEmpty()) {
            PdfPCell empty = bodyCell("Không có hóa đơn nhà cung cấp phát sinh trong kỳ đối chiếu.", fonts.small(), Element.ALIGN_CENTER);
            empty.setColspan(7);
            table.addCell(empty);
        } else {
            for (int i = 0; i < invoices.size(); i++) {
                SupplierInvoice inv = invoices.get(i);
                String supplierInvDisplay = inv.getInvoiceSymbol() != null && !inv.getInvoiceSymbol().isBlank()
                        ? inv.getInvoiceSymbol() + " / " + inv.getSupplierInvoiceNo()
                        : inv.getSupplierInvoiceNo();
                table.addCell(bodyCell(String.valueOf(i + 1), fonts.small(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(inv.getSystemInvoiceCode(), fonts.small(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(supplierInvDisplay, fonts.small(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(formatDate(inv.getInvoiceDate()), fonts.small(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(formatDate(inv.getDueDate()), fonts.small(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(money(inv.getTotalAmount()), fonts.small(), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(money(inv.getRemainingAmount()), fonts.small(), Element.ALIGN_RIGHT));
            }
        }
        document.add(table);
    }

    private void addVoucherTable(
            Document document,
            List<PaymentVoucher> vouchers,
            Map<UUID, List<SupplierPaymentAllocation>> allocationsByVoucher,
            Fonts fonts) throws DocumentException {
        sectionTitle(document, "II. CHI TIẾT CHỨNG TỪ THANH TOÁN TRONG KỲ", fonts);
        PdfPTable table = new PdfPTable(new float[]{0.45f, 1.25f, 0.9f, 1.05f, 1.15f, 2.2f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);

        for (String header : List.of("STT", "Số phiếu chi", "Ngày chi", "Phương thức", "Tổng trừ nợ", "Diễn giải")) {
            table.addCell(headerCell(header, fonts));
        }

        if (vouchers.isEmpty()) {
            PdfPCell empty = bodyCell("Không có chứng từ thanh toán cho nhà cung cấp trong kỳ đối chiếu.", fonts.small(), Element.ALIGN_CENTER);
            empty.setColspan(6);
            table.addCell(empty);
        } else {
            for (int i = 0; i < vouchers.size(); i++) {
                PaymentVoucher v = vouchers.get(i);
                BigDecimal settled = settledAmountOf(v, allocationsByVoucher.get(v.getVoucherId()));
                String methodLabel = v.getPaymentMethod() == VoucherPaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản";
                table.addCell(bodyCell(String.valueOf(i + 1), fonts.small(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(v.getVoucherCode(), fonts.small(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(formatDate(v.getVoucherDate()), fonts.small(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(methodLabel, fonts.small(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(money(settled), fonts.small(), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(blank(v.getReason()), fonts.small(), Element.ALIGN_LEFT));
            }
        }
        document.add(table);
    }

    private void addLegalConfirmationAndSignatures(Document document, LocalDate periodTo, Fonts fonts) throws DocumentException {
        Paragraph note = new Paragraph(
                "Hai bên đã cùng kiểm tra, đối chiếu và thống nhất số liệu công nợ phải trả tính đến hết ngày "
                        + formatDate(periodTo)
                        + ". Biên bản được lập thành 02 bản có giá trị pháp lý như nhau, mỗi bên giữ 01 bản.",
                fonts.small());
        note.setSpacingBefore(10);
        document.add(note);

        PdfPTable signatures = new PdfPTable(new float[]{1.0f, 1.0f});
        signatures.setWidthPercentage(100);
        signatures.setSpacingBefore(22);

        for (String role : List.of("ĐẠI DIỆN BÊN MUA (" + StoreDocumentProfile.STORE_NAME + ")", "ĐẠI DIỆN NHÀ CUNG CẤP")) {
            PdfPCell cell = new PdfPCell();
            cell.setBorder(PdfPCell.NO_BORDER);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setMinimumHeight(72);

            Paragraph title = new Paragraph(role, fonts.bold());
            title.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(title);

            Paragraph hint = new Paragraph("(Ký, ghi rõ họ tên, đóng dấu)", fonts.small());
            hint.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(hint);

            signatures.addCell(cell);
        }
        document.add(signatures);
    }

    private void sectionTitle(Document document, String title, Fonts fonts) throws DocumentException {
        Paragraph paragraph = new Paragraph(title, fonts.bold());
        paragraph.setSpacingBefore(10);
        paragraph.setSpacingAfter(4);
        document.add(paragraph);
    }

    private PdfPCell headerCell(String value, Fonts fonts) {
        PdfPCell cell = bodyCell(value, fonts.header(), Element.ALIGN_CENTER);
        cell.setBackgroundColor(HEADER_BLUE);
        return cell;
    }

    private PdfPCell summaryLabel(String value, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(value, font));
        cell.setPadding(5);
        cell.setBorderColor(BORDER);
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        return cell;
    }

    private PdfPCell summaryValue(String value, Font font) {
        PdfPCell cell = summaryLabel(value, font);
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        return cell;
    }

    private PdfPCell bodyCell(String value, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(blank(value), font));
        cell.setPadding(4);
        cell.setBorderColor(BORDER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setHorizontalAlignment(alignment);
        return cell;
    }

    private String formatDate(LocalDate date) {
        return date == null ? "—" : DATE_FORMAT.format(date);
    }

    private String money(BigDecimal value) {
        NumberFormat formatter = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        formatter.setMaximumFractionDigits(0);
        formatter.setMinimumFractionDigits(0);
        return formatter.format(nvl(value)) + " đ";
    }

    private String blank(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private String sanitizeFilenamePart(String value) {
        if (value == null || value.isBlank()) {
            return "ncc";
        }
        return value.trim().replaceAll("[^a-zA-Z0-9_-]", "-");
    }

    private Fonts fonts() {
        try {
            BaseFont base = BaseFont.createFont(resolveFontPath(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            return new Fonts(
                    new Font(base, 9),
                    new Font(base, 9, Font.BOLD),
                    new Font(base, 8),
                    new Font(base, 8, Font.BOLD),
                    new Font(base, 8, Font.BOLD, Color.WHITE),
                    new Font(base, 13, Font.BOLD, HEADER_BLUE));
        } catch (Exception exception) {
            throw new IllegalStateException("Yêu cầu font hỗ trợ tiếng Việt để xuất biên bản đối chiếu công nợ PDF.", exception);
        }
    }

    private String resolveFontPath() {
        String configured = System.getenv("AQUASUITE_PDF_FONT_PATH");
        List<String> candidates = List.of(
                configured == null ? "" : configured,
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "C:\\Windows\\Fonts\\arial.ttf");
        return candidates.stream()
                .filter(path -> !path.isBlank())
                .filter(path -> new File(path).isFile())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Không tìm thấy font PDF tương thích tiếng Việt; vui lòng cấu hình AQUASUITE_PDF_FONT_PATH."));
    }

    private record Fonts(Font normal, Font bold, Font small, Font smallBold, Font header, Font title) {}
}
