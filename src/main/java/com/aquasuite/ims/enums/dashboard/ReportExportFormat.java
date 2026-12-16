package com.aquasuite.ims.enums.dashboard;

import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;

import java.util.Locale;

/** Định dạng file hỗ trợ xuất báo cáo kinh doanh (FE-11). */
public enum ReportExportFormat {
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
    PDF("application/pdf", "pdf");

    private final String contentType;
    private final String extension;

    ReportExportFormat(String contentType, String extension) {
        this.contentType = contentType;
        this.extension = extension;
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extension;
    }

    /** Chuyển chuỗi định dạng (không phân biệt hoa/thường) sang enum; mặc định XLSX nếu bỏ trống. */
    public static ReportExportFormat parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return XLSX;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "XLSX", "EXCEL" -> XLSX;
            case "PDF" -> PDF;
            default -> throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        };
    }
}
