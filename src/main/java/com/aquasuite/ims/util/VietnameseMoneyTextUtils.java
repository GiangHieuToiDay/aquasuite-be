package com.aquasuite.ims.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Tiện ích đọc số tiền VNĐ bằng chữ tiếng Việt chuẩn cho chứng từ kế toán
 * (Mẫu 01-TT, 02-TT, 05-TT, Ủy nhiệm chi, Biên bản đối chiếu công nợ).
 */
public final class VietnameseMoneyTextUtils {

    private static final String[] DIGITS = {
            "không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín"
    };

    private static final String[] UNITS = {
            "", "nghìn", "triệu", "tỷ", "nghìn tỷ", "triệu tỷ"
    };

    private VietnameseMoneyTextUtils() {
    }

    public static String toVietnameseWords(BigDecimal amount) {
        if (amount == null) {
            return "Không đồng chẵn";
        }
        long rounded = amount.setScale(0, RoundingMode.HALF_UP).abs().longValue();
        if (rounded == 0L) {
            return "Không đồng chẵn";
        }

        int[] groups = new int[6];
        int groupCount = 0;
        long temp = rounded;
        while (temp > 0 && groupCount < groups.length) {
            groups[groupCount++] = (int) (temp % 1000L);
            temp /= 1000L;
        }

        StringBuilder sb = new StringBuilder();
        boolean hasHigherNonZero = false;
        for (int i = groupCount - 1; i >= 0; i--) {
            int group = groups[i];
            if (group == 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(readThreeDigits(group, hasHigherNonZero));
            if (!UNITS[i].isEmpty()) {
                sb.append(' ').append(UNITS[i]);
            }
            hasHigherNonZero = true;
        }

        if (amount.signum() < 0) {
            sb.insert(0, "Âm ");
        }
        String text = sb.toString().trim().replaceAll("\\s+", " ");
        String capitalized = Character.toUpperCase(text.charAt(0)) + text.substring(1);
        return capitalized + " đồng chẵn";
    }

    private static String readThreeDigits(int number, boolean fullHundreds) {
        int hundreds = number / 100;
        int tens = (number % 100) / 10;
        int ones = number % 10;
        StringBuilder part = new StringBuilder();

        if (hundreds > 0 || fullHundreds) {
            part.append(DIGITS[hundreds]).append(" trăm");
            if (tens == 0 && ones > 0) {
                part.append(" lẻ");
            }
        }

        if (tens > 1) {
            if (part.length() > 0) part.append(' ');
            part.append(DIGITS[tens]).append(" mươi");
            if (ones == 1) {
                part.append(" mốt");
            } else if (ones == 4) {
                part.append(" tư");
            } else if (ones == 5) {
                part.append(" lăm");
            } else if (ones > 0) {
                part.append(' ').append(DIGITS[ones]);
            }
        } else if (tens == 1) {
            if (part.length() > 0) part.append(' ');
            part.append("mười");
            if (ones == 5) {
                part.append(" lăm");
            } else if (ones > 0) {
                part.append(' ').append(DIGITS[ones]);
            }
        } else if (ones > 0) {
            if (part.length() > 0) part.append(' ');
            part.append(DIGITS[ones]);
        }

        return part.toString();
    }
}
