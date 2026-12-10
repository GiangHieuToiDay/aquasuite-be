package com.aquasuite.ims.service.fulfillment.impl;

import com.aquasuite.ims.service.fulfillment.DeliveryIssueNotePdfService;
import com.aquasuite.ims.service.fulfillment.DeliveryService;
import com.aquasuite.ims.util.StoreDocumentProfile;

import com.aquasuite.ims.exception.fulfillment.FulfillmentErrorCode;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.exception.AppException;
import lombok.RequiredArgsConstructor;
import org.openpdf.text.*;
import org.openpdf.text.pdf.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Kết xuất chứng từ dùng khi xuất kho và bàn giao hàng.
 */
@Service
@RequiredArgsConstructor
public class DeliveryIssueNotePdfServiceImpl implements DeliveryIssueNotePdfService {
    private final DeliveryService deliveries;
    private final SalesQueryService orders;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final Color BLUE = new Color(30, 64, 175);
    private static final Color LIGHT_BLUE = new Color(239, 246, 255);
    private static final Color ZEBRA = new Color(248, 250, 252);
    private static final Color BORDER = new Color(203, 213, 225);
    private static final Color MUTED = new Color(71, 85, 105);

    /**
     * Kết xuất phiếu xuất kho kiêm giao hàng từ đợt đã xác nhận và dữ liệu hóa đơn.
     *
     * @param id mã định danh đợt giao
     * @return nội dung PDF dưới dạng mảng byte
     */
    @Transactional(readOnly = true)
    @Override
    public byte[] generate(UUID id) {
        // detail performs object-level authorization, including assigned-shipper ownership.
        var detail = deliveries.detail(id);
        var row = detail.delivery();
        if (row.confirmedAt() == null || List.of("DRAFT", "CANCELLED").contains(row.deliveryStatus()))
            throw new AppException(FulfillmentErrorCode.INVALID_STATE);
        var order = orders.read(row.orderId());
        var invoice = row.salesInvoiceId() == null ? null : orders.invoice(row.salesInvoiceId());
        try (var output = new ByteArrayOutputStream()) {
            String configured = System.getenv("AQUASUITE_PDF_FONT_PATH");
            String fontPath = List.of(configured == null ? "" : configured,
                    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", "C:/Windows/Fonts/arial.ttf")
                    .stream().filter(p -> !p.isBlank() && Files.isRegularFile(Path.of(p)))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Configure AQUASUITE_PDF_FONT_PATH"));
            BaseFont base = BaseFont.createFont(fontPath, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            Font normal = new Font(base, 10);
            Font small = new Font(base, 9, Font.NORMAL, MUTED);
            Font label = new Font(base, 9, Font.BOLD, BLUE);
            Font tableHeader = new Font(base, 9, Font.BOLD, Color.WHITE);
            Document document = new Document(PageSize.A4, 36, 36, 32, 42);
            PdfWriter writer = PdfWriter.getInstance(document, output);
            writer.setPageEvent(new PdfPageEventHelper() {
                @Override public void onEndPage(PdfWriter w, Document d) {
                    PdfContentByte canvas = w.getDirectContent();
                    canvas.saveState();
                    canvas.setColorStroke(BORDER);
                    canvas.setLineWidth(0.5f);
                    canvas.moveTo(d.left(), 36);
                    canvas.lineTo(d.right(), 36);
                    canvas.stroke();
                    canvas.restoreState();
                    ColumnText.showTextAligned(w.getDirectContent(), Element.ALIGN_LEFT,
                            new Phrase(text(row.deliveryCode()), small), d.left(), 24, 0);
                    ColumnText.showTextAligned(w.getDirectContent(), Element.ALIGN_RIGHT,
                            new Phrase("Trang " + w.getPageNumber(), small), d.right(), 24, 0);
                }
            });
            document.open();
            document.add(centered(StoreDocumentProfile.STORE_NAME, new Font(base, 13, Font.BOLD)));
            document.add(centered(StoreDocumentProfile.STORE_ADDRESS_AND_PHONES, small));
            Paragraph title = centered("PHIẾU XUẤT KHO KIÊM GIAO HÀNG", new Font(base, 19, Font.BOLD, BLUE));
            title.setSpacingBefore(12);
            document.add(title);
            Paragraph reference = centered("Số phiếu: " + text(row.deliveryCode()) + "    |    Đợt giao: "
                    + (row.batchNo() == null ? "—" : row.batchNo()), small);
            reference.setSpacingAfter(15);
            document.add(reference);

            PdfPTable info = new PdfPTable(new float[]{1.15f, 1f});
            info.setWidthPercentage(100);
            info.addCell(infoCell("NGƯỜI NHẬN HÀNG", label, normal, LIGHT_BLUE,
                    "Người nhận: " + text(row.recipientName()),
                    "Điện thoại: " + text(row.recipientPhone()),
                    "Địa chỉ giao: " + text(row.deliveryAddress()),
                    "Hẹn giao (giờ Việt Nam): " + date(row.scheduledDate())));
            info.addCell(infoCell("CHỨNG TỪ & VẬN CHUYỂN", label, normal, Color.WHITE,
                    "Đơn hàng: " + text(order.orderCode()),
                    "Hóa đơn: " + (invoice == null ? "—" : text(invoice.invoiceCode())),
                    "Kho xuất: " + text(row.warehouseCode()),
                    "Xác nhận xuất: " + date(row.confirmedAt()),
                    "Người giao: " + text(detail.shipperName()),
                    "Điện thoại người giao: " + text(detail.shipperPhone())));
            document.add(info);

            PdfPTable table = new PdfPTable(new float[]{0.65f, 1.55f, 3.3f, 0.95f, 1.65f});
            table.setWidthPercentage(100);
            table.setSpacingBefore(14);
            table.setSpacingAfter(12);
            table.setHeaderRows(1);
            for (String heading : List.of("STT", "SKU", "Sản phẩm / biến thể", "SL xuất", "Serial")) {
                table.addCell(cell(heading, tableHeader, BLUE, Element.ALIGN_CENTER));
            }
            int index = 0;
            for (var item : detail.items()) {
                Color background = ++index % 2 == 0 ? ZEBRA : Color.WHITE;
                table.addCell(cell(String.valueOf(index), normal, background, Element.ALIGN_CENTER));
                table.addCell(cell(item.sku(), normal, background, Element.ALIGN_LEFT));
                table.addCell(cell(text(item.productName()) + "\n" + text(item.variantName()), normal, background, Element.ALIGN_LEFT));
                table.addCell(cell(item.quantity().stripTrailingZeros().toPlainString(), normal, background, Element.ALIGN_RIGHT));
                String serial = item.serialNumbers() == null ? "—" : String.join(", ", item.serialNumbers());
                table.addCell(cell(serial, normal, background, Element.ALIGN_LEFT));
            }
            document.add(table);
            String cod = Boolean.TRUE.equals(row.codRequired())
                    ? NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(row.codAmount()) + " VND"
                    : "Không thu COD";
            PdfPTable collection = new PdfPTable(new float[]{1f, 1f});
            collection.setWidthPercentage(100);
            collection.setKeepTogether(true);
            collection.addCell(cell("COD CẦN THU", label, LIGHT_BLUE, Element.ALIGN_LEFT));
            collection.addCell(cell(cod, new Font(base, 12, Font.BOLD, BLUE), LIGHT_BLUE, Element.ALIGN_RIGHT));
            document.add(collection);
            Paragraph note = new Paragraph("Ghi chú: " + text(row.note()), normal);
            note.setSpacingBefore(8);
            document.add(note);
            document.add(new Paragraph("Phiếu dùng để xuất kho và bàn giao hàng; không xác nhận đã thu tiền.", small));
            PdfPTable signatures = new PdfPTable(3);
            signatures.setWidthPercentage(100);
            signatures.setSpacingBefore(18);
            signatures.setKeepTogether(true);
            for (String role : List.of("NGƯỜI XUẤT KHO", "NGƯỜI VẬN CHUYỂN", "NGƯỜI NHẬN HÀNG")) {
                PdfPCell signature = new PdfPCell();
                signature.setBorder(Rectangle.TOP);
                signature.setBorderColor(BORDER);
                signature.setPaddingTop(10);
                signature.setMinimumHeight(85);
                signature.addElement(centered(role, label));
                signature.addElement(centered("(Ký, ghi rõ họ tên)", small));
                signatures.addCell(signature);
            }
            document.add(signatures);
            document.close();
            return output.toByteArray();
        } catch (Exception e) { throw new IllegalStateException("Unable to generate delivery issue note PDF", e); }
    }

    private static String text(String s) { return s == null || s.isBlank() ? "—" : s; }
    private static String date(OffsetDateTime value) { return value == null ? "—" : DATE.format(value); }
    private static Paragraph centered(String value, Font font) {
        Paragraph paragraph = new Paragraph(value, font);
        paragraph.setAlignment(Element.ALIGN_CENTER);
        return paragraph;
    }

    private static PdfPCell infoCell(String heading, Font label, Font normal, Color background, String... lines) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(9);
        cell.setBorderColor(BORDER);
        cell.setBackgroundColor(background);
        Paragraph title = new Paragraph(heading, label);
        title.setSpacingAfter(4);
        cell.addElement(title);
        for (String line : lines) {
            cell.addElement(new Paragraph(14, line, normal));
        }
        return cell;
    }

    private static PdfPCell cell(String value, Font font, Color background, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text(value), font));
        cell.setPadding(6);
        cell.setBorderColor(BORDER);
        cell.setBackgroundColor(background);
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }
}
