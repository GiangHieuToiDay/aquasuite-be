package com.aquasuite.ims.exception.finance;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum FinancialReportErrorCode implements BaseErrorCode {
    INVALID_DATE_RANGE("RPT_001", "Khoảng thời gian truy vấn báo cáo không hợp lệ (từ ngày không được sau đến ngày)", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_REPORT_TYPE("RPT_002", "Loại báo cáo xuất file không được hỗ trợ: {0}", HttpStatus.BAD_REQUEST),
    EXPORT_GENERATION_FAILED("RPT_003", "Không thể khởi tạo tệp báo cáo lúc này", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_PNL_LINE_CODE("RPT_004", "Mã chỉ tiêu báo cáo Kết quả HĐKD không hợp lệ: {0}", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus status;
}
