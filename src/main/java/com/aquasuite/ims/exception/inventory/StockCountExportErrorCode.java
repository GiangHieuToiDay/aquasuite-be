package com.aquasuite.ims.exception.inventory;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum StockCountExportErrorCode implements BaseErrorCode {
    NO_ROWS("INV_EXPORT_001", "Không có dữ liệu tồn kho phù hợp để xuất phiếu kiểm kê.", HttpStatus.BAD_REQUEST),
    TOO_MANY_ROWS("INV_EXPORT_002", "Phạm vi xuất vượt quá {0} dòng. Vui lòng thu hẹp bộ lọc.", HttpStatus.BAD_REQUEST),
    INVALID_SLIP_STATE("INV_EXPORT_003", "Trạng thái phiếu kiểm kê không hợp lệ để xuất.", HttpStatus.CONFLICT),
    WORKBOOK_FAILED("INV_EXPORT_004", "Không thể tạo file phiếu kiểm kê. Vui lòng thử lại.", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final String message;
    private final HttpStatus status;
}
