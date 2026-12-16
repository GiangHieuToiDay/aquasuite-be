package com.aquasuite.ims.exception.finance;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AccountsPayableErrorCode implements BaseErrorCode {
    SUPPLIER_NOT_FOUND("AP_001", "Không tìm thấy nhà cung cấp yêu cầu", HttpStatus.NOT_FOUND),
    PURCHASE_ORDER_NOT_FOUND("AP_002", "Không tìm thấy đơn đặt hàng mua (PO)", HttpStatus.NOT_FOUND),
    PURCHASE_ORDER_SUPPLIER_MISMATCH("AP_003", "Đơn mua hàng không thuộc nhà cung cấp đã chọn", HttpStatus.BAD_REQUEST),
    GOODS_RECEIPT_NOT_FOUND("AP_004", "Không tìm thấy phiếu nhập kho (GRN) hoặc phiếu chưa xác nhận", HttpStatus.BAD_REQUEST),
    DUPLICATE_SUPPLIER_INVOICE("AP_005", "Số hóa đơn và ký hiệu của nhà cung cấp này đã được ghi nhận trong hệ thống", HttpStatus.CONFLICT),
    SUPPLIER_INVOICE_NOT_FOUND("AP_006", "Không tìm thấy hóa đơn nhà cung cấp yêu cầu", HttpStatus.NOT_FOUND),
    SUPPLIER_INVOICE_ITEMS_EMPTY("AP_007", "Hóa đơn nhà cung cấp phải có ít nhất một dòng hàng hóa hợp lệ", HttpStatus.BAD_REQUEST),
    PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH("AP_008", "Hóa đơn NCC đang có sai lệch đối chiếu 3 chiều chưa được Chủ cửa hàng phê duyệt giải trình; không thể lập phiếu chi", HttpStatus.CONFLICT),
    INVOICE_ALREADY_PAID_OR_VOIDED("AP_009", "Hóa đơn NCC đã tất toán hoặc đã hủy, không thể phân bổ thêm thanh toán", HttpStatus.CONFLICT),
    ALLOCATION_EXCEEDS_REMAINING_DEBT("AP_010", "Số tiền phân bổ cộng chiết khấu vượt quá dư nợ còn phải trả của hóa đơn NCC", HttpStatus.BAD_REQUEST),
    DISCREPANCY_NOTE_REQUIRED("AP_011", "Bắt buộc nhập lý do giải trình khi phê duyệt ngoại lệ chênh lệch 3 chiều", HttpStatus.BAD_REQUEST),
    INVALID_DUE_DATE("AP_012", "Hạn thanh toán không được nhỏ hơn ngày lập hóa đơn", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus status;
}
