package com.aquasuite.ims.exception.purchasing;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PurchasingErrorCode implements BaseErrorCode {

    INVALID_BATCH("PO_023", "Kiểm tra nhóm NCC, kho và danh sách SKU (tối đa 500).", HttpStatus.BAD_REQUEST),
    BATCH_CONFLICT("PO_024", "Khóa tạo đơn đã được sử dụng với dữ liệu khác.", HttpStatus.CONFLICT),
    APPROVAL_REQUIRED("PO_025", "Cần đồng ý liên kết NCC với sản phẩm {0}.", HttpStatus.CONFLICT),
    PO_NOT_FOUND("PO_001", "Không tìm thấy đơn mua hàng yêu cầu", HttpStatus.NOT_FOUND),
    SUPPLIER_NOT_FOUND("PO_002", "Không tìm thấy nhà cung cấp: {0}", HttpStatus.NOT_FOUND),
    SUPPLIER_NOT_ACTIVE("PO_003", "Nhà cung cấp {0} không còn ở trạng thái hoạt động", HttpStatus.BAD_REQUEST),
    SKU_NOT_FOUND("PO_004", "Không tìm thấy SKU: {0}", HttpStatus.NOT_FOUND),
    SKU_NOT_ACTIVE("PO_005", "SKU {0} không ở trạng thái hoạt động", HttpStatus.BAD_REQUEST),
    PO_ITEMS_EMPTY("PO_006", "Đơn mua hàng phải có ít nhất một dòng sản phẩm", HttpStatus.BAD_REQUEST),
    PO_CANNOT_EDIT("PO_007", "Chỉ có thể chỉnh sửa đơn mua hàng ở trạng thái nháp (DRAFT)", HttpStatus.BAD_REQUEST),
    PO_VERSION_CONFLICT("PO_008", "Đơn mua hàng đã bị thay đổi bởi người khác, vui lòng tải lại trang", HttpStatus.CONFLICT),
    PO_CONFIRM_MISSING_PRICE("PO_009", "Dòng hàng SKU {0} chưa có đơn giá nhập, không thể xác nhận đơn", HttpStatus.BAD_REQUEST),
    PO_CANNOT_CONFIRM_STATUS("PO_010", "Chỉ có thể xác nhận đơn mua hàng đang ở trạng thái DRAFT", HttpStatus.BAD_REQUEST),
    PO_CANNOT_CANCEL_RECEIPT_EXISTS("PO_011", "Không thể hủy PO đã có phiếu nhập kho được xác nhận hoặc đang có phiếu nhập nháp", HttpStatus.BAD_REQUEST),
    PO_CANNOT_CANCEL_STATUS("PO_012", "Chỉ có thể hủy đơn mua hàng ở trạng thái DRAFT hoặc CONFIRMED", HttpStatus.BAD_REQUEST),
    PO_CANNOT_CLOSE_STATUS("PO_013", "Chỉ có thể đóng PO ở trạng thái PARTIALLY_RECEIVED", HttpStatus.BAD_REQUEST),
    PO_CANNOT_CLOSE_DRAFT_RECEIPT("PO_014", "Không thể đóng PO khi còn phiếu nhập kho ở trạng thái nháp (DRAFT)", HttpStatus.BAD_REQUEST),
    CANCEL_REASON_REQUIRED("PO_015", "Bắt buộc phải nhập lý do hủy đơn", HttpStatus.BAD_REQUEST),
    CLOSE_REASON_REQUIRED("PO_016", "Bắt buộc phải nhập lý do đóng PO", HttpStatus.BAD_REQUEST),
    INVALID_QUANTITY("PO_017", "Số lượng đặt cho SKU {0} phải lớn hơn 0 và đúng quy cách đơn vị", HttpStatus.BAD_REQUEST),
    INVALID_UNIT_COST("PO_018", "Đơn giá nhập cho SKU {0} phải lớn hơn hoặc bằng 0", HttpStatus.BAD_REQUEST),
    DUPLICATE_SKU_IN_PO("PO_019", "SKU {0} đã xuất hiện trong đơn mua hàng", HttpStatus.BAD_REQUEST),
    PO_RECEIPT_EXCEEDS_REMAINING("PO_020", "Số lượng nhận của SKU {0} vượt quá số còn phải nhận của đơn mua hàng", HttpStatus.BAD_REQUEST),
    PO_NOT_RECEIVABLE("PO_021", "Đơn mua hàng không còn ở trạng thái cho phép nhận hàng. Trạng thái hiện tại: {0}", HttpStatus.CONFLICT),
    PO_RECEIPT_ITEM_NOT_IN_PO("PO_022", "Dòng nhận {0} không thuộc đơn mua hàng hoặc số lượng không hợp lệ", HttpStatus.BAD_REQUEST),
    SUPPLIER_CODE_EXISTS("SUP_001", "Mã nhà cung cấp {0} đã tồn tại trong hệ thống", HttpStatus.CONFLICT),
    SUPPLIER_HAS_ACTIVE_POS("SUP_002", "Không thể ngừng hợp tác vì nhà cung cấp đang có đơn mua hàng chưa hoàn thành: {0}", HttpStatus.BAD_REQUEST),
    SUPPLIER_HAS_DRAFT_POS_CONFIRM_REQUIRED("SUP_003", "Nhà cung cấp đang có đơn mua hàng bản nháp ({0}). Cần xác nhận hủy các đơn nháp trước khi ngừng hợp tác", HttpStatus.CONFLICT),
    PRODUCT_NOT_FOUND("SUP_004", "Không tìm thấy sản phẩm: {0}", HttpStatus.NOT_FOUND),
    SUPPLIER_PRODUCT_NOT_FOUND("SUP_005", "Sản phẩm {0} chưa được liên kết với nhà cung cấp này", HttpStatus.NOT_FOUND);

    private final String code;
    private final String message;
    private final HttpStatus status;
}