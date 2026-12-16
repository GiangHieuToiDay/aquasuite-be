package com.aquasuite.ims.dto.dashboard.response;

/** Kết quả file báo cáo đã được kết xuất (Excel hoặc PDF) sẵn sàng trả về HTTP response. */
public record ExportedReportFile(
        String fileName,
        String contentType,
        byte[] bytes) {}
