package com.aquasuite.ims.exception.sales;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

@Getter
@RequiredArgsConstructor
public enum OrderModificationErrorCode implements BaseErrorCode {
    REQUEST_NOT_FOUND("ORDER_MOD_001", "Không tìm thấy yêu cầu đổi hoặc hủy đơn.", HttpStatus.NOT_FOUND),
    INVALID_REQUEST_STATE("ORDER_MOD_002", "Yêu cầu không còn ở trạng thái phù hợp để thực hiện thao tác này.", HttpStatus.CONFLICT),
    ORDER_NOT_ELIGIBLE("ORDER_MOD_003", "Chỉ có thể đổi hoặc hủy đơn đang chờ xác nhận hoặc đang xử lý và chưa xuất kho.", HttpStatus.CONFLICT),
    OWNER_APPROVAL_REQUIRED("ORDER_MOD_004", "Chỉ Chủ cửa hàng được duyệt yêu cầu đổi hàng hoặc hủy đơn.", HttpStatus.FORBIDDEN),
    ADDRESS_REQUIRED("ORDER_MOD_005", "Vui lòng nhập địa chỉ giao hàng mới.", HttpStatus.BAD_REQUEST),
    RESULT_INVOICE_NOT_FOUND("ORDER_MOD_006", "Không tìm thấy hóa đơn kết quả.", HttpStatus.NOT_FOUND),
    RESULT_INVOICE_MISMATCH("ORDER_MOD_007", "Hóa đơn kết quả không khớp với đơn hàng hoặc giá trị thay đổi đã duyệt. Vui lòng kiểm tra đơn, loại và tổng tiền hóa đơn.", HttpStatus.CONFLICT),
    APPROVED_SNAPSHOT_MISSING("ORDER_MOD_017", "Yêu cầu cũ chưa lưu giá đã duyệt; cần kiểm tra lại trước khi hoàn tất.", HttpStatus.CONFLICT),
    REFUND_NOT_VERIFIED("ORDER_MOD_016", "Khoản hoàn tiền cho khách chưa được xác minh. Vui lòng hoàn tất phiếu chi trước.", HttpStatus.CONFLICT),
    REFUND_NOT_FOUND("ORDER_MOD_008", "Không tìm thấy khoản hoàn tiền của yêu cầu. Vui lòng kiểm tra lại phiếu chi.", HttpStatus.CONFLICT),
    REPLACEMENT_SKU_NOT_FOUND("ORDER_MOD_009", "Không tìm thấy SKU thay thế hoặc SKU đã ngừng hoạt động.", HttpStatus.NOT_FOUND),
    DRAFT_INVOICE_REQUIRED("ORDER_MOD_010", "Không thể hoàn tất theo cách này vì đơn đã có hóa đơn phát hành hoặc hóa đơn điện tử.", HttpStatus.CONFLICT),
    INVALID_ITEM_CHANGE("ORDER_MOD_011", "Không thể xử lý vì dòng hàng hoặc hóa đơn hiện tại không khớp với yêu cầu. Vui lòng kiểm tra lại đơn và các hóa đơn liên quan.", HttpStatus.CONFLICT),
    DUPLICATE_ACTIVE_REQUEST("ORDER_MOD_012", "Đơn hàng đã có yêu cầu đổi hoặc hủy đang chờ xử lý. Vui lòng xử lý yêu cầu đó trước.", HttpStatus.CONFLICT),
    ITEMS_REQUIRED_FOR_ITEM_CHANGE("ORDER_MOD_013", "Vui lòng chọn ít nhất một dòng hàng cần đổi hoặc giảm.", HttpStatus.BAD_REQUEST),
    INVALID_REQUESTED_ITEM("ORDER_MOD_014", "Dòng hàng, số lượng hoặc SKU thay thế không hợp lệ. Vui lòng kiểm tra lại.", HttpStatus.BAD_REQUEST),
    EMPTY_ORDER_NOT_ALLOWED("ORDER_MOD_018", "Không thể bỏ hết hàng bằng yêu cầu đổi hoặc giảm hàng. Vui lòng giữ lại ít nhất một sản phẩm hoặc chọn hủy toàn bộ đơn.", HttpStatus.BAD_REQUEST),
    PICKUP_ADDRESS_CHANGE_NOT_ALLOWED("ORDER_MOD_019", "Đơn nhận hàng tại quầy không có địa chỉ giao hàng để thay đổi.", HttpStatus.BAD_REQUEST),
    INTERNAL_INVOICE_UNSAFE("ORDER_MOD_020", "Không thể xử lý hóa đơn cửa hàng: thông tin HĐĐT chưa đầy đủ hoặc hóa đơn không còn phù hợp. Vui lòng kiểm tra lại.", HttpStatus.CONFLICT),
    DELIVERY_DRAFT_BLOCKS_INTERNAL_INVOICE("ORDER_MOD_021", "Đơn có đợt giao chưa xác nhận. Vui lòng hủy đợt giao nháp trước khi duyệt hoặc hoàn tất yêu cầu.", HttpStatus.CONFLICT),
    CREDIT_CHECK_UNAVAILABLE("ORDER_MOD_022", "Không kiểm tra được hạn mức công nợ. Vui lòng thử lại trước khi duyệt thay đổi làm tăng giá trị đơn.", HttpStatus.CONFLICT),
    PENDING_CONFIRMATION_ITEM_CHANGE_NOT_SUPPORTED("ORDER_MOD_015",
            "Đơn đang chờ xác nhận chỉ được đổi hàng khi thanh toán tiền mặt và chưa có khoản thu đã xác minh.", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatusCode status;
}
