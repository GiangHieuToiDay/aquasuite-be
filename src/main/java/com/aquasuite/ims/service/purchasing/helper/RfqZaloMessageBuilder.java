package com.aquasuite.ims.service.purchasing.helper;

import java.math.BigDecimal;
import java.util.List;

/**
 * Tạo nội dung tin nhắn mẫu chuẩn tiếng Việt để nhân viên copy sang Zalo gửi nhà cung cấp xin báo giá.
 * Không chứa thông tin giá nhập.
 */
public final class RfqZaloMessageBuilder {

    public record RfqMessageLine(String productName, String sku, BigDecimal quantity, String unit) {
    }

    private RfqZaloMessageBuilder() {
    }

    public static String buildMessage(String rfqCode, List<RfqMessageLine> lines) {
        StringBuilder sb = new StringBuilder();
        sb.append("Xin chào anh/chị!\n");
        sb.append("Thám Vân Home");
        if (rfqCode != null && !rfqCode.isBlank()) {
            sb.append(" (Mã YC: ").append(rfqCode).append(')');
        }
        sb.append(" đang có nhu cầu nhập các sản phẩm sau:\n");
        for (RfqMessageLine line : lines) {
            sb.append("- ")
                    .append(line.productName() != null ? line.productName() : line.sku())
                    .append(" (SKU: ").append(line.sku()).append("): ")
                    .append(formatQty(line.quantity()));
            if (line.unit() != null && !line.unit().isBlank()) {
                sb.append(' ').append(line.unit());
            }
            sb.append('\n');
        }
        sb.append("Anh/chị hỗ trợ báo giá giúp em nhé ạ!");
        return sb.toString();
    }

    private static String formatQty(BigDecimal qty) {
        if (qty == null) {
            return "0";
        }
        BigDecimal stripped = qty.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0).toPlainString() : stripped.toPlainString();
    }
}
