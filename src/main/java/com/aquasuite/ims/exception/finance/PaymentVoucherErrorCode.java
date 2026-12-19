package com.aquasuite.ims.exception.finance;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PaymentVoucherErrorCode implements BaseErrorCode {
    GOODS_RECEIPT_VOUCHER_EXISTS("PV_017", "Phiếu nhập đã có phiếu chi còn hiệu lực", HttpStatus.CONFLICT),
    INVALID_GOODS_RECEIPT("PV_018", "Phiếu nhập không hợp lệ hoặc chưa xác nhận", HttpStatus.BAD_REQUEST),
    GOODS_RECEIPT_PAYMENT_MISMATCH("PV_019", "Nhà cung cấp hoặc số tiền không khớp phiếu nhập", HttpStatus.BAD_REQUEST),
    GOODS_RECEIPT_PAYMENT_METHOD_MISMATCH("PV_020", "Phương thức chi không khớp loại tài khoản quỹ", HttpStatus.BAD_REQUEST),
    CASH_ACCOUNT_NOT_FOUND("PV_001", "Không tìm thấy quỹ tiền mặt hoặc tài khoản ngân hàng", HttpStatus.NOT_FOUND),
    CASH_ACCOUNT_INACTIVE("PV_002", "Tài khoản quỹ đang tạm ngưng hoạt động", HttpStatus.BAD_REQUEST),
    CASH_ACCOUNT_CODE_EXISTS("PV_003", "Mã tài khoản quỹ đã tồn tại: {0}", HttpStatus.CONFLICT),
    INSUFFICIENT_CASH_BALANCE("PV_004", "Số dư quỹ không đủ để thực hiện chi tiền", HttpStatus.CONFLICT),
    VOUCHER_NOT_FOUND("PV_005", "Không tìm thấy phiếu chi yêu cầu", HttpStatus.NOT_FOUND),
    INVALID_VOUCHER_STATUS("PV_006", "Trạng thái phiếu chi hiện tại ({0}) không cho phép thực hiện thao tác này", HttpStatus.CONFLICT),
    OWNER_APPROVAL_REQUIRED("PV_007", "Phiếu chi trên 20.000.000 VNĐ bắt buộc phải do Chủ cửa hàng (SHOP_OWNER) phê duyệt", HttpStatus.FORBIDDEN),
    SELF_APPROVAL_FORBIDDEN("PV_008", "Người lập phiếu không được phép tự phê duyệt phiếu chi do chính mình tạo", HttpStatus.FORBIDDEN),
    REASON_REQUIRED("PV_009", "Vui lòng nhập đầy đủ lý do từ chối hoặc đảo bút toán", HttpStatus.BAD_REQUEST),
    REFUND_TRANSACTION_NOT_ELIGIBLE("PV_010", "Bút toán hoàn tiền khách hàng không tồn tại hoặc không còn ở trạng thái chờ hoàn", HttpStatus.CONFLICT),
    REFUND_VOUCHER_ALREADY_CREATED("PV_011", "Đã có phiếu chi đang xử lý cho khoản hoàn tiền khách hàng này", HttpStatus.CONFLICT),
    REFUND_AMOUNT_MISMATCH("PV_012", "Số tiền phiếu chi không khớp với số tiền chờ hoàn của giao dịch gốc", HttpStatus.BAD_REQUEST),
    INTERNAL_TRANSFER_TARGET_INVALID("PV_013", "Chuyển quỹ nội bộ bắt buộc chọn tài khoản nhận khác tài khoản chi", HttpStatus.BAD_REQUEST),
    PAID_VOUCHER_IMMUTABLE("PV_014", "Phiếu chi đã xác nhận thực chi không thể chỉnh sửa hoặc xóa; hãy dùng nghiệp vụ Đảo phiếu (Void)", HttpStatus.CONFLICT),
    IDEMPOTENCY_CONFLICT("PV_015", "Mã yêu cầu chống gửi trùng đã được sử dụng", HttpStatus.CONFLICT),
    INVALID_SUPPLIER_ALLOCATION("PV_016", "Dữ liệu phân bổ hóa đơn nhà cung cấp không hợp lệ: {0}", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus status;
}
