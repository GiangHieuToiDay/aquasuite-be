package com.aquasuite.ims.service.finance;
import com.aquasuite.ims.dto.finance.response.StatementDocument;

import com.aquasuite.ims.dto.finance.response.CustomerDebtDetailResponse;
import com.aquasuite.ims.dto.finance.response.InvoiceDebtResponse;
import com.aquasuite.ims.dto.finance.response.PaymentReceiptResponse;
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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.awt.Color;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Generates an internal debt statement; it is not a legal tax invoice. */
@Service
public class StatementPdfService {
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(VIETNAM_ZONE);
    private static final Color HEADER_BLUE = new Color(30, 64, 175);
    private static final Color LIGHT_BLUE = new Color(239, 246, 255);
    private static final Color BORDER = new Color(148, 163, 184);

    public StatementDocument generate(CustomerDebtDetailResponse detail) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 32, 32, 30, 30);
            PdfWriter.getInstance(document, output);
            document.open();

            Fonts fonts = fonts();
            addStoreHeader(document, fonts);
            addCustomerInformation(document, detail, fonts);
            addInvoiceTable(document, detail.invoices(), fonts);
            addReceiptTable(document, detail.verifiedReceipts(), fonts);
            addSummary(document, detail, fonts);
            addSignatures(document, fonts);

            document.close();
            return new StatementDocument("sao-ke-cong-no-" + detail.customer().customerCode() + ".pdf", output.toByteArray());
        } catch (DocumentException exception) {
            throw new IllegalStateException("Unable to generate statement PDF", exception);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Unable to close statement PDF output", exception);
        }
    }

    /**
     * Xuất PDF Biên bản đối chiếu và xác nhận công nợ phải thu khách hàng (UC-13.7).
     */
    public StatementDocument generateReconciliationMinutes(
            CustomerDebtDetailResponse detail,
            LocalDate from,
            LocalDate to) {
        LocalDate effectiveTo = to != null ? to : LocalDate.now(VIETNAM_ZONE);
        LocalDate effectiveFrom = from != null ? from : effectiveTo.withDayOfMonth(1);
        if (effectiveFrom.isAfter(effectiveTo)) {
            effectiveFrom = effectiveTo;
        }

        List<InvoiceDebtResponse> allInvoices = detail.invoices() != null ? detail.invoices() : List.of();
        List<PaymentReceiptResponse> allReceipts = detail.verifiedReceipts() != null ? detail.verifiedReceipts() : List.of();

        BigDecimal openingInvoices = BigDecimal.ZERO;
        BigDecimal periodIncrease = BigDecimal.ZERO;
        List<InvoiceDebtResponse> periodInvoices = new ArrayList<>();
        for (InvoiceDebtResponse invoice : allInvoices) {
            OffsetDateTime dt = invoice.signedAt() != null ? invoice.signedAt() : invoice.issueDate();
            LocalDate invDate = dt != null ? dt.atZoneSameInstant(VIETNAM_ZONE).toLocalDate() : effectiveTo;
            BigDecimal total = safeAmount(invoice.totalAmount());
            if (invDate.isBefore(effectiveFrom)) {
                openingInvoices = openingInvoices.add(total);
            } else if (!invDate.isAfter(effectiveTo)) {
                periodIncrease = periodIncrease.add(total);
                periodInvoices.add(invoice);
            }
        }

        BigDecimal openingReceipts = BigDecimal.ZERO;
        BigDecimal periodDecrease = BigDecimal.ZERO;
        List<PaymentReceiptResponse> periodReceipts = new ArrayList<>();
        for (PaymentReceiptResponse receipt : allReceipts) {
            LocalDate rxDate = receipt.transactionDate() != null
                    ? receipt.transactionDate().atZoneSameInstant(VIETNAM_ZONE).toLocalDate()
                    : effectiveTo;
            BigDecimal amount = safeAmount(receipt.amount());
            if (rxDate.isBefore(effectiveFrom)) {
                openingReceipts = openingReceipts.add(amount);
            } else if (!rxDate.isAfter(effectiveTo)) {
                periodDecrease = periodDecrease.add(amount);
                periodReceipts.add(receipt);
            }
        }

        BigDecimal openingBalance = openingInvoices.subtract(openingReceipts);
        BigDecimal closingBalance = openingBalance.add(periodIncrease).subtract(periodDecrease);
        String closingInWords = VietnameseMoneyTextUtils.toVietnameseWords(closingBalance);

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 34, 34, 28, 28);
            PdfWriter.getInstance(document, output);
            document.open();

            Fonts fonts = fonts();
            addReconciliationHeader(document, detail, effectiveFrom, effectiveTo, fonts);
            addPartyInformation(document, detail, fonts);
            addReconciliationSummaryTable(document, detail, effectiveFrom, effectiveTo,
                    openingBalance, periodIncrease, periodDecrease, closingBalance, closingInWords, fonts);
            addPeriodInvoiceTable(document, periodInvoices, fonts);
            addPeriodReceiptTable(document, periodReceipts, fonts);
            addReconciliationClosingAndSignatures(document, effectiveTo, fonts);

            document.close();
            String code = detail.customer() != null && detail.customer().customerCode() != null
                    ? detail.customer().customerCode()
                    : "customer";
            return new StatementDocument("bien-ban-doi-chieu-cong-no-" + code + ".pdf", output.toByteArray());
        } catch (DocumentException exception) {
            throw new IllegalStateException("Unable to generate AR reconciliation minutes PDF", exception);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Unable to close AR reconciliation minutes PDF output", exception);
        }
    }

    private void addReconciliationHeader(
            Document document,
            CustomerDebtDetailResponse detail,
            LocalDate from,
            LocalDate to,
            Fonts fonts) throws DocumentException {
        Paragraph motto = new Paragraph("CỘNG HÒA XÃ HỘI CHỦ NGHĨA VIỆT NAM", fonts.bold());
        motto.setAlignment(Element.ALIGN_CENTER);
        document.add(motto);

        Paragraph subMotto = new Paragraph("Độc lập - Tự do - Hạnh phúc", fonts.smallBold());
        subMotto.setAlignment(Element.ALIGN_CENTER);
        subMotto.setSpacingAfter(8);
        document.add(subMotto);

        Paragraph title = new Paragraph("BIÊN BẢN ĐỐI CHIẾU VÀ XÁC NHẬN CÔNG NỢ PHẢI THU KHÁCH HÀNG", fonts.title());
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingBefore(4);
        document.add(title);

        String customerCode = detail.customer() != null ? blank(detail.customer().customerCode()) : "—";
        Paragraph meta = new Paragraph(
                "Số: BBDC-PT-" + customerCode + "-" + to.format(DateTimeFormatter.BASIC_ISO_DATE)
                        + "  |  Kỳ đối chiếu: Từ ngày " + formatDate(from) + " đến ngày " + formatDate(to),
                fonts.small());
        meta.setAlignment(Element.ALIGN_CENTER);
        meta.setSpacingBefore(4);
        meta.setSpacingAfter(10);
        document.add(meta);

        Paragraph intro = new Paragraph(
                "Hôm nay, ngày " + to.getDayOfMonth() + " tháng " + to.getMonthValue() + " năm " + to.getYear()
                        + ", hai bên chúng tôi cùng tiến hành đối chiếu và xác nhận số liệu công nợ phải thu phát sinh trong kỳ như sau:",
                fonts.normal());
        intro.setSpacingAfter(8);
        document.add(intro);
    }

    private void addPartyInformation(Document document, CustomerDebtDetailResponse detail, Fonts fonts)
            throws DocumentException {
        PdfPTable table = new PdfPTable(new float[] {1.25f, 2.75f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(10);

        PdfPCell partyAHeader = bodyCell("BÊN A: ĐƠN VỊ BÁN HÀNG (BÊN GHI SỔ PHẢI THU)", fonts.header(), Element.ALIGN_LEFT);
        partyAHeader.setBackgroundColor(HEADER_BLUE);
        partyAHeader.setColspan(2);
        table.addCell(partyAHeader);

        table.addCell(labelCell("Đơn vị", fonts));
        table.addCell(valueCell(StoreDocumentProfile.STORE_NAME, fonts));
        table.addCell(labelCell("Địa chỉ", fonts));
        table.addCell(valueCell(StoreDocumentProfile.STORE_ADDRESS, fonts));
        table.addCell(labelCell("Điện thoại", fonts));
        table.addCell(valueCell(StoreDocumentProfile.STORE_PHONES, fonts));
        table.addCell(labelCell("Lĩnh vực kinh doanh", fonts));
        table.addCell(valueCell(StoreDocumentProfile.SPECIALTY_LINE_1 + "; " + StoreDocumentProfile.SPECIALTY_LINE_2, fonts));
        table.addCell(labelCell("Đại diện đối chiếu", fonts));
        table.addCell(valueCell("Bộ phận Kế toán Công nợ - Tài chính", fonts));

        PdfPCell partyBHeader = bodyCell("BÊN B: KHÁCH HÀNG (BÊN MUA HÀNG)", fonts.header(), Element.ALIGN_LEFT);
        partyBHeader.setBackgroundColor(HEADER_BLUE);
        partyBHeader.setColspan(2);
        table.addCell(partyBHeader);

        var customer = detail.customer();
        String address = (customer != null && customer.addresses() != null && !customer.addresses().isEmpty())
                ? customer.addresses().getFirst()
                : "—";
        table.addCell(labelCell("Mã / Tên khách hàng", fonts));
        table.addCell(valueCell(
                (customer != null ? blank(customer.customerCode()) : "—")
                        + " - " + (customer != null ? blank(customer.customerName()) : "—"),
                fonts));
        table.addCell(labelCell("Đơn vị / Công ty", fonts));
        table.addCell(valueCell(customer != null ? customer.companyName() : null, fonts));
        table.addCell(labelCell("Mã số thuế", fonts));
        table.addCell(valueCell(customer != null ? customer.taxCode() : null, fonts));
        table.addCell(labelCell("Điện thoại / Email", fonts));
        table.addCell(valueCell(
                (customer != null ? blank(customer.phone()) : "—")
                        + " / " + (customer != null ? blank(customer.email()) : "—"),
                fonts));
        table.addCell(labelCell("Địa chỉ", fonts));
        table.addCell(valueCell(address, fonts));

        document.add(table);
    }

    private void addReconciliationSummaryTable(
            Document document,
            CustomerDebtDetailResponse detail,
            LocalDate from,
            LocalDate to,
            BigDecimal openingBalance,
            BigDecimal periodIncrease,
            BigDecimal periodDecrease,
            BigDecimal closingBalance,
            String closingInWords,
            Fonts fonts) throws DocumentException {
        sectionTitle(document, "I. TỔNG HỢP SỐ LIỆU ĐỐI CHIẾU CÔNG NỢ", fonts);
        PdfPTable table = new PdfPTable(new float[] {0.5f, 3.3f, 1.5f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        table.addCell(headerCell("STT", fonts));
        table.addCell(headerCell("Chỉ tiêu đối chiếu", fonts));
        table.addCell(headerCell("Số tiền (VNĐ)", fonts));

        table.addCell(bodyCell("1", fonts.normal(), Element.ALIGN_CENTER));
        table.addCell(bodyCell("Số dư nợ đầu kỳ (trước ngày " + formatDate(from) + ")", fonts.normal(), Element.ALIGN_LEFT));
        table.addCell(bodyCell(money(openingBalance), fonts.normal(), Element.ALIGN_RIGHT));

        table.addCell(bodyCell("2", fonts.normal(), Element.ALIGN_CENTER));
        table.addCell(bodyCell("Phát sinh tăng trong kỳ (Hóa đơn bán hàng từ " + formatDate(from) + " đến " + formatDate(to) + ")", fonts.normal(), Element.ALIGN_LEFT));
        table.addCell(bodyCell(money(periodIncrease), fonts.normal(), Element.ALIGN_RIGHT));

        table.addCell(bodyCell("3", fonts.normal(), Element.ALIGN_CENTER));
        table.addCell(bodyCell("Phát sinh giảm trong kỳ (Khoản thanh toán đã xác minh trong kỳ)", fonts.normal(), Element.ALIGN_LEFT));
        table.addCell(bodyCell(money(periodDecrease), fonts.normal(), Element.ALIGN_RIGHT));

        table.addCell(bodyCell("4", fonts.bold(), Element.ALIGN_CENTER));
        table.addCell(bodyCell("SỐ DƯ NỢ CUỐI KỲ PHẢI THU (tính đến ngày " + formatDate(to) + ") [= 1 + 2 - 3]", fonts.bold(), Element.ALIGN_LEFT));
        table.addCell(bodyCell(money(closingBalance), fonts.bold(), Element.ALIGN_RIGHT));

        document.add(table);

        Paragraph wordsPara = new Paragraph("Số tiền bằng chữ: " + closingInWords + ".", fonts.bold());
        wordsPara.setSpacingBefore(6);
        document.add(wordsPara);

        if (detail.summary() != null) {
            Paragraph refNote = new Paragraph(
                    "Tham chiếu sổ theo dõi hiện tại: Tổng dư nợ hiện hành " + money(detail.summary().outstandingBalance())
                            + " (trong đó quá hạn: " + money(detail.summary().overdueBalance()) + ").",
                    fonts.small());
            refNote.setSpacingBefore(2);
            document.add(refNote);
        }
    }

    private void addPeriodInvoiceTable(Document document, List<InvoiceDebtResponse> invoices, Fonts fonts)
            throws DocumentException {
        sectionTitle(document, "II. CHI TIẾT HÓA ĐƠN PHÁT SINH TRONG KỲ", fonts);
        PdfPTable table = new PdfPTable(new float[] {0.45f, 1.35f, 1.0f, 1.0f, 1.15f, 1.15f, 1.15f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : List.of("STT", "Mã hóa đơn", "Ngày phát hành", "Hạn TT", "Tổng tiền", "Đã trả", "Còn lại")) {
            table.addCell(headerCell(header, fonts));
        }
        if (invoices.isEmpty()) {
            PdfPCell empty = bodyCell("Không có hóa đơn phát sinh trong kỳ đối chiếu.", fonts.normal(), Element.ALIGN_CENTER);
            empty.setColspan(7);
            table.addCell(empty);
        } else {
            for (int index = 0; index < invoices.size(); index++) {
                InvoiceDebtResponse invoice = invoices.get(index);
                table.addCell(bodyCell(String.valueOf(index + 1), fonts.normal(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(invoice.invoiceCode(), fonts.normal(), Element.ALIGN_LEFT));
                OffsetDateTime dt = invoice.signedAt() != null ? invoice.signedAt() : invoice.issueDate();
                table.addCell(bodyCell(dt == null ? "—" : DATE_FORMAT.format(dt.atZoneSameInstant(VIETNAM_ZONE).toLocalDate()), fonts.normal(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(formatDate(invoice.dueDate()), fonts.normal(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(money(invoice.totalAmount()), fonts.normal(), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(money(invoice.verifiedPaidAmount()), fonts.normal(), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(money(invoice.outstandingAmount()), fonts.normal(), Element.ALIGN_RIGHT));
            }
        }
        document.add(table);
    }

    private void addPeriodReceiptTable(Document document, List<PaymentReceiptResponse> receipts, Fonts fonts)
            throws DocumentException {
        sectionTitle(document, "III. CHI TIẾT CÁC KHOẢN THANH TOÁN ĐÃ XÁC MINH TRONG KỲ", fonts);
        PdfPTable table = new PdfPTable(new float[] {0.55f, 1.45f, 1.2f, 1.5f, 1.3f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : List.of("STT", "Mã chứng từ thu", "Ngày thu", "Phương thức", "Số tiền (VNĐ)")) {
            table.addCell(headerCell(header, fonts));
        }
        if (receipts.isEmpty()) {
            PdfPCell empty = bodyCell("Không có khoản thanh toán đã xác minh trong kỳ đối chiếu.", fonts.normal(), Element.ALIGN_CENTER);
            empty.setColspan(5);
            table.addCell(empty);
        } else {
            for (int index = 0; index < receipts.size(); index++) {
                PaymentReceiptResponse receipt = receipts.get(index);
                table.addCell(bodyCell(String.valueOf(index + 1), fonts.normal(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(receipt.transactionCode(), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(receipt.transactionDate() == null ? "—" : DATE_TIME_FORMAT.format(receipt.transactionDate()), fonts.normal(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(receipt.paymentMethod(), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(money(receipt.amount()), fonts.normal(), Element.ALIGN_RIGHT));
            }
        }
        document.add(table);
    }

    private void addReconciliationClosingAndSignatures(Document document, LocalDate to, Fonts fonts)
            throws DocumentException {
        Paragraph commitment = new Paragraph(
                "Hai bên thống nhất xác nhận số liệu trên là đúng thực tế tính đến hết ngày " + formatDate(to)
                        + ". Biên bản được lập thành 02 (hai) bản có giá trị pháp lý như nhau, mỗi bên giữ 01 (một) bản để làm căn cứ thanh toán và hạch toán kế toán.",
                fonts.small());
        commitment.setSpacingBefore(10);
        document.add(commitment);

        PdfPTable signatures = new PdfPTable(2);
        signatures.setWidthPercentage(100);
        signatures.setSpacingBefore(18);
        for (String role : List.of("ĐẠI DIỆN BÊN A (" + StoreDocumentProfile.STORE_NAME + ")", "ĐẠI DIỆN BÊN B (KHÁCH HÀNG)")) {
            PdfPCell cell = new PdfPCell();
            cell.setBorder(PdfPCell.NO_BORDER);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setMinimumHeight(78);
            Paragraph pRole = new Paragraph(role, fonts.bold());
            pRole.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(pRole);
            Paragraph hint = new Paragraph("(Ký, ghi rõ họ tên và đóng dấu)", fonts.small());
            hint.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(hint);
            signatures.addCell(cell);
        }
        document.add(signatures);
    }

    private BigDecimal safeAmount(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private void addStoreHeader(Document document, Fonts fonts) throws DocumentException {
        Paragraph brand = new Paragraph(StoreDocumentProfile.STORE_NAME, fonts.brand());
        brand.setAlignment(Element.ALIGN_CENTER);
        document.add(brand);

        Paragraph spec1 = new Paragraph(StoreDocumentProfile.SPECIALTY_LINE_1, fonts.small());
        spec1.setAlignment(Element.ALIGN_CENTER);
        document.add(spec1);

        Paragraph spec2 = new Paragraph(StoreDocumentProfile.SPECIALTY_LINE_2, fonts.small());
        spec2.setAlignment(Element.ALIGN_CENTER);
        document.add(spec2);

        Paragraph addr = new Paragraph(StoreDocumentProfile.STORE_ADDRESS, fonts.small());
        addr.setAlignment(Element.ALIGN_CENTER);
        document.add(addr);

        Paragraph phone = new Paragraph("Điện thoại: " + StoreDocumentProfile.STORE_PHONES, fonts.small());
        phone.setAlignment(Element.ALIGN_CENTER);
        document.add(phone);

        Paragraph title = new Paragraph("SAO KÊ CÔNG NỢ KHÁCH HÀNG", fonts.title());
        title.setSpacingBefore(12);
        title.setAlignment(Element.ALIGN_CENTER);
        document.add(title);

        Paragraph generatedAt = new Paragraph("Ngày lập: " + DATE_TIME_FORMAT.format(java.time.Instant.now()), fonts.small());
        generatedAt.setAlignment(Element.ALIGN_CENTER);
        generatedAt.setSpacingAfter(10);
        document.add(generatedAt);
    }

    private void addCustomerInformation(Document document, CustomerDebtDetailResponse detail, Fonts fonts) throws DocumentException {
        PdfPTable info = new PdfPTable(new float[] {1.05f, 1.85f, 1.05f, 1.85f});
        info.setWidthPercentage(100);
        info.setSpacingAfter(12);
        info.addCell(labelCell("Mã khách hàng", fonts));
        info.addCell(valueCell(detail.customer().customerCode(), fonts));
        info.addCell(labelCell("Tên khách hàng", fonts));
        info.addCell(valueCell(detail.customer().customerName(), fonts));
        info.addCell(labelCell("Số điện thoại", fonts));
        info.addCell(valueCell(detail.customer().phone(), fonts));
        info.addCell(labelCell("Email", fonts));
        info.addCell(valueCell(detail.customer().email(), fonts));
        info.addCell(labelCell("Nhóm khách hàng", fonts));
        info.addCell(valueCell(detail.customer().customerType(), fonts));
        info.addCell(labelCell("Kỳ hạn tín dụng", fonts));
        info.addCell(valueCell(detail.customer().creditTermDays() == null ? "—" : detail.customer().creditTermDays() + " ngày", fonts));
        document.add(info);
    }

    private void addInvoiceTable(Document document, List<InvoiceDebtResponse> invoices, Fonts fonts) throws DocumentException {
        sectionTitle(document, "CHI TIẾT HÓA ĐƠN CÒN THEO DÕI", fonts);
        PdfPTable table = new PdfPTable(new float[] {0.45f, 1.35f, 1.05f, 1.0f, 1.25f, 1.15f, 1.15f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : List.of("STT", "Mã hóa đơn", "Ngày phát hành", "Hạn thanh toán", "Tổng tiền", "Đã trả", "Còn nợ")) {
            table.addCell(headerCell(header, fonts));
        }
        if (invoices.isEmpty()) {
            PdfPCell empty = bodyCell("Chưa có hóa đơn điện tử được phát hành cho khách hàng.", fonts.normal(), Element.ALIGN_CENTER);
            empty.setColspan(7);
            table.addCell(empty);
        } else {
            for (int index = 0; index < invoices.size(); index++) {
                InvoiceDebtResponse invoice = invoices.get(index);
                table.addCell(bodyCell(String.valueOf(index + 1), fonts.normal(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(invoice.invoiceCode(), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(invoice.issueDate() == null ? "—" : DATE_TIME_FORMAT.format(invoice.issueDate()), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(formatDate(invoice.dueDate()), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(money(invoice.totalAmount()), fonts.normal(), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(money(invoice.verifiedPaidAmount()), fonts.normal(), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(money(invoice.outstandingAmount()), fonts.normal(), Element.ALIGN_RIGHT));
            }
        }
        document.add(table);
    }

    private void addReceiptTable(Document document, List<PaymentReceiptResponse> receipts, Fonts fonts) throws DocumentException {
        sectionTitle(document, "CÁC KHOẢN THU ĐÃ XÁC MINH", fonts);
        PdfPTable table = new PdfPTable(new float[] {0.55f, 1.35f, 1.25f, 1.6f, 1.2f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : List.of("STT", "Mã giao dịch", "Ngày thu", "Phương thức", "Số tiền")) {
            table.addCell(headerCell(header, fonts));
        }
        if (receipts.isEmpty()) {
            PdfPCell empty = bodyCell("Chưa có khoản thu đã xác minh.", fonts.normal(), Element.ALIGN_CENTER);
            empty.setColspan(5);
            table.addCell(empty);
        } else {
            for (int index = 0; index < receipts.size(); index++) {
                PaymentReceiptResponse receipt = receipts.get(index);
                table.addCell(bodyCell(String.valueOf(index + 1), fonts.normal(), Element.ALIGN_CENTER));
                table.addCell(bodyCell(receipt.transactionCode(), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(receipt.transactionDate() == null ? "—" : DATE_TIME_FORMAT.format(receipt.transactionDate()), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(receipt.paymentMethod(), fonts.normal(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(money(receipt.amount()), fonts.normal(), Element.ALIGN_RIGHT));
            }
        }
        document.add(table);
    }

    private void addSummary(Document document, CustomerDebtDetailResponse detail, Fonts fonts) throws DocumentException {
        PdfPTable summary = new PdfPTable(new float[] {3.0f, 1.4f});
        summary.setWidthPercentage(62);
        summary.setHorizontalAlignment(Element.ALIGN_RIGHT);
        summary.setSpacingBefore(12);
        summary.addCell(summaryLabel("Dư nợ hóa đơn đã phát hành", fonts.normal()));
        summary.addCell(summaryValue(money(detail.summary().issuedInvoiceReceivable()), fonts.normal()));
        summary.addCell(summaryLabel("Khoản thu đơn chưa phân bổ", fonts.normal()));
        summary.addCell(summaryValue(money(detail.unallocatedVerifiedReceiptAmount()), fonts.normal()));
        summary.addCell(summaryLabel("Nợ quá hạn", fonts.normal()));
        summary.addCell(summaryValue(money(detail.summary().overdueBalance()), fonts.normal()));
        summary.addCell(summaryLabel("Hạn mức tín dụng còn lại", fonts.normal()));
        summary.addCell(summaryValue(money(detail.summary().availableCredit()), fonts.normal()));
        summary.addCell(summaryLabel("TỔNG DƯ NỢ HIỆN TẠI", fonts.bold()));
        summary.addCell(summaryValue(money(detail.summary().outstandingBalance()), fonts.bold()));
        document.add(summary);

        Paragraph note = new Paragraph("Ghi chú: Đây là sao kê công nợ nội bộ, không thay thế hóa đơn điện tử hoặc chứng từ thanh toán hợp pháp.", fonts.small());
        note.setSpacingBefore(10);
        document.add(note);
    }

    private void addSignatures(Document document, Fonts fonts) throws DocumentException {
        PdfPTable signatures = new PdfPTable(3);
        signatures.setWidthPercentage(100);
        signatures.setSpacingBefore(28);
        for (String role : List.of("NGƯỜI LẬP", "KẾ TOÁN", "KHÁCH HÀNG")) {
            PdfPCell cell = new PdfPCell();
            cell.setBorder(PdfPCell.NO_BORDER);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setMinimumHeight(68);
            cell.addElement(new Paragraph(role, fonts.bold()));
            Paragraph hint = new Paragraph("(Ký, họ tên)", fonts.small());
            hint.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(hint);
            signatures.addCell(cell);
        }
        document.add(signatures);
    }

    private void sectionTitle(Document document, String title, Fonts fonts) throws DocumentException {
        Paragraph paragraph = new Paragraph(title, fonts.bold());
        paragraph.setSpacingBefore(12);
        paragraph.setSpacingAfter(5);
        document.add(paragraph);
    }

    private PdfPCell labelCell(String value, Fonts fonts) {
        PdfPCell cell = bodyCell(value, fonts.smallBold(), Element.ALIGN_LEFT);
        cell.setBackgroundColor(LIGHT_BLUE);
        return cell;
    }

    private PdfPCell valueCell(String value, Fonts fonts) {
        return bodyCell(blank(value), fonts.small(), Element.ALIGN_LEFT);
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
        return formatter.format(value == null ? BigDecimal.ZERO : value) + " đ";
    }

    private String blank(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private Fonts fonts() {
        try {
            BaseFont base = BaseFont.createFont(resolveFontPath(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            return new Fonts(new Font(base, 9), new Font(base, 9, Font.BOLD), new Font(base, 8),
                    new Font(base, 8, Font.BOLD), new Font(base, 9, Font.BOLD, Color.WHITE),
                    new Font(base, 14, Font.BOLD), new Font(base, 16, Font.BOLD, HEADER_BLUE));
        } catch (Exception exception) {
            throw new IllegalStateException("A Vietnamese-capable PDF font is required to generate customer statements.", exception);
        }
    }

    private String resolveFontPath() {
        String configured = System.getenv("AQUASUITE_PDF_FONT_PATH");
        List<String> candidates = List.of(
                configured == null ? "" : configured,
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
                "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf",
                "C:\\Windows\\Fonts\\arial.ttf",
                "C:\\Windows\\Fonts\\tahoma.ttf",
                "C:\\Windows\\Fonts\\times.ttf");
        return candidates.stream().filter(path -> !path.isBlank()).filter(path -> new File(path).isFile()).findFirst()
                .orElseThrow(() -> new IllegalStateException("No compatible PDF font found; configure AQUASUITE_PDF_FONT_PATH."));
    }

    private record Fonts(Font normal, Font bold, Font small, Font smallBold, Font header, Font title, Font brand) {}
}
