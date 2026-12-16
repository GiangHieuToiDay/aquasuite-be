package com.aquasuite.ims.integration.sales;

import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.sales.EInvoiceErrorCode;
import com.aquasuite.ims.util.VietnameseMoneyTextUtils;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Triển khai gửi email thông báo Hóa đơn điện tử qua SMTP ({@link JavaMailSender}) với định dạng tiếng Việt đầy đủ.
 */
@Component
@RequiredArgsConstructor
public class SmtpEInvoiceEmailNotificationPort implements EInvoiceEmailNotificationPort {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final JavaMailSender mailSender;

    @Override
    public void sendEInvoiceNotification(EInvoiceEmailPayload payload) {
        String subject = buildSubject(payload);
        String body = buildBody(payload);
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setTo(payload.recipientEmail());
            helper.setSubject(subject);
            helper.setText(body, false);
            mailSender.send(message);
        } catch (Exception ex) {
            throw new AppException(EInvoiceErrorCode.PROVIDER_CALL_FAILED,
                    "Không thể gửi email HĐĐT: " + ex.getMessage());
        }
    }

    static String buildSubject(EInvoiceEmailPayload payload) {
        String symbol = payload.invoiceSymbol() != null ? payload.invoiceSymbol() : "1C26TAA";
        return String.format("[AquaSuite] Thông báo phát hành Hóa đơn điện tử %s số %s (%s)",
                symbol, payload.providerInvoiceId(), payload.invoiceCode());
    }

    static String buildBody(EInvoiceEmailPayload payload) {
        String customerName = payload.customerName() != null && !payload.customerName().isBlank()
                ? payload.customerName()
                : "Quý khách";
        String symbol = payload.invoiceSymbol() != null && !payload.invoiceSymbol().isBlank()
                ? payload.invoiceSymbol()
                : "1C26TAA";
        String signedAtStr = payload.signedAt() != null
                ? payload.signedAt().atZoneSameInstant(VIETNAM_ZONE).format(DATE_TIME_FORMATTER)
                : "-";
        BigDecimal total = payload.totalAmount() != null ? payload.totalAmount() : BigDecimal.ZERO;
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        nf.setMaximumFractionDigits(0);
        String formattedTotal = nf.format(total) + " VNĐ";
        String amountWords = VietnameseMoneyTextUtils.toVietnameseWords(total);

        StringBuilder sb = new StringBuilder();
        sb.append("Kính gửi ").append(customerName).append(",\n\n");
        sb.append("Công ty TNHH AquaSuite Việt Nam trân trọng thông báo Hóa đơn điện tử của Quý khách đã được phát hành với thông tin chi tiết như sau:\n");
        sb.append("- Mã chứng từ nội bộ: ").append(payload.invoiceCode()).append("\n");
        sb.append("- Ký hiệu hóa đơn: ").append(symbol).append("\n");
        sb.append("- Số hóa đơn điện tử: ").append(payload.providerInvoiceId()).append("\n");
        sb.append("- Ngày lập / Ký số: ").append(signedAtStr).append("\n");
        sb.append("- Tổng tiền thanh toán: ").append(formattedTotal).append(" (").append(amountWords).append(")\n");
        sb.append("- Mã tra cứu hóa đơn: ").append(payload.lookupCode() != null ? payload.lookupCode() : "-").append("\n");
        sb.append("- Đơn vị cung cấp HĐĐT: ").append(payload.providerCode() != null ? payload.providerCode() : "-").append("\n");
        if (payload.legalReferenceText() != null && !payload.legalReferenceText().isBlank()) {
            sb.append("- Tham chiếu pháp lý (NĐ 70/2025/NĐ-CP): ").append(payload.legalReferenceText()).append("\n");
        }
        if (payload.customMessage() != null && !payload.customMessage().isBlank()) {
            sb.append("\nGhi chú: ").append(payload.customMessage().trim()).append("\n");
        }
        sb.append("\nTrân trọng cảm ơn Quý khách đã tin tưởng sử dụng sản phẩm & dịch vụ của AquaSuite.\n");
        return sb.toString();
    }
}
