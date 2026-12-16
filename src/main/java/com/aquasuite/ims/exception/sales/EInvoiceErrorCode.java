package com.aquasuite.ims.exception.sales;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum EInvoiceErrorCode implements BaseErrorCode {
    SIGNED_EINVOICE_CANCELLATION_FORBIDDEN(
            "EINV_001",
            "Theo Nghị định 70/2025/NĐ-CP và Thông tư 32/2025/TT-BTC, hóa đơn điện tử đã phát hành/ký số không được phép hủy; vui lòng lập Thông báo 04/SS-HĐĐT hoặc Hóa đơn Điều chỉnh / Thay thế",
            HttpStatus.CONFLICT),
    INVOICE_NOT_ISSUED_FOR_EINVOICE("EINV_002", "Hóa đơn nội bộ phải ở trạng thái Đã phát hành (ISSUED/DISPATCHED) trước khi phát hành HĐĐT", HttpStatus.CONFLICT),
    EINVOICE_NOT_LINKED("EINV_003", "Hóa đơn này chưa phát hành hóa đơn điện tử nên chưa thể gửi email hoặc xử lý sai sót HĐĐT", HttpStatus.CONFLICT),
    EINVOICE_ALREADY_ISSUED("EINV_004", "Hóa đơn này đã được cấp mã hóa đơn điện tử", HttpStatus.CONFLICT),
    NOTICE_04SS_ONLY_FOR_NAME_ADDRESS(
            "EINV_005",
            "Mẫu 04/SS-HĐĐT không lập lại hóa đơn chỉ áp dụng khi sai tên hoặc địa chỉ người mua nhưng đúng MST và các nội dung khác",
            HttpStatus.BAD_REQUEST),
    AGREEMENT_REQUIRED_FOR_B2B_ADJUSTMENT(
            "EINV_006",
            "Khách hàng doanh nghiệp/nhà thầu có MST bắt buộc phải nhập Số và Ngày Biên bản thỏa thuận sai sót trước khi lập Hóa đơn Điều chỉnh hoặc Thay thế",
            HttpStatus.BAD_REQUEST),
    CUSTOMER_EMAIL_MISSING("EINV_007", "Vui lòng nhập địa chỉ email người nhận hợp lệ để gửi hóa đơn điện tử", HttpStatus.BAD_REQUEST),
    PROVIDER_NOT_CONFIGURED("EINV_008", "Chưa cấu hình thông tin kết nối nhà cung cấp HĐĐT qua biến môi trường ({0})", HttpStatus.BAD_REQUEST),
    PROVIDER_CALL_FAILED("EINV_009", "Lỗi giao tiếp với cổng Hóa đơn điện tử: {0}", HttpStatus.BAD_GATEWAY),
    INVALID_ADJUSTMENT_ACTION("EINV_010", "Loại xử lý sai sót chỉ nhận giá trị ADJUSTMENT (Điều chỉnh) hoặc REPLACEMENT (Thay thế)", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus status;
}
