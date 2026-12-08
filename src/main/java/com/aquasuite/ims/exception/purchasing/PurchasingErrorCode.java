package com.aquasuite.ims.exception.purchasing;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PurchasingErrorCode implements BaseErrorCode {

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

    // RFQ errors (PR 3)
    RFQ_NOT_FOUND("RFQ_001", "Không tìm thấy yêu cầu báo giá (RFQ)", HttpStatus.NOT_FOUND),
    RFQ_NOT_DRAFT("RFQ_002", "Chỉ có thể chỉnh sửa yêu cầu báo giá khi ở trạng thái Bản nháp (DRAFT)", HttpStatus.CONFLICT),
    RFQ_INVALID_STATUS_TRANSITION("RFQ_003", "Chuyển trạng thái yêu cầu báo giá không hợp lệ", HttpStatus.CONFLICT),
    RFQ_EMPTY_ITEMS("RFQ_004", "Yêu cầu báo giá phải có ít nhất một sản phẩm", HttpStatus.BAD_REQUEST),
    RFQ_DUPLICATE_SKU("RFQ_005", "Mã SKU {0} bị trùng trong cùng yêu cầu báo giá", HttpStatus.BAD_REQUEST),
    RFQ_INVALID_QUANTITY("RFQ_006", "Số lượng yêu cầu báo giá cho SKU {0} không hợp lệ", HttpStatus.BAD_REQUEST),
    RFQ_OPTIMISTIC_LOCK("RFQ_007", "Yêu cầu báo giá đã bị cập nhật bởi người khác, vui lòng tải lại", HttpStatus.CONFLICT),

    // Supplier Quotation errors (PR 4)
    SQ_NOT_FOUND("SQ_001", "Không tìm thấy báo giá nhà cung cấp", HttpStatus.NOT_FOUND),
    SQ_NOT_DRAFT("SQ_002", "Chỉ có thể chỉnh sửa báo giá nhà cung cấp khi ở trạng thái Bản nháp (DRAFT)", HttpStatus.CONFLICT),
    SQ_LOCKED_BY_PO("SQ_003", "Báo giá đã được xác nhận trên đơn mua hàng (CONFIRMED+) nên bị khóa sửa; hãy Lưu trữ hoặc Nhân bản bản mới", HttpStatus.CONFLICT),
    SQ_DUPLICATE_QUOTE_NO("SQ_004", "Số báo giá của nhà cung cấp này đã tồn tại trên một báo giá chưa lưu trữ", HttpStatus.CONFLICT),
    SQ_VAT_RATE_REQUIRED("SQ_005", "Khi chọn giá đã gồm VAT thì bắt buộc phải nhập thuế suất VAT (%)", HttpStatus.BAD_REQUEST),
    SQ_INVALID_DATES("SQ_006", "Ngày hết hạn hiệu lực phải lớn hơn hoặc bằng ngày báo giá", HttpStatus.BAD_REQUEST),
    SQ_ATTACHMENT_REQUIRED("SQ_007", "Báo giá phải có ít nhất 1 tệp chứng từ gốc đính kèm trước khi kích hoạt", HttpStatus.BAD_REQUEST),
    SQ_EMPTY_ITEMS("SQ_008", "Báo giá phải có ít nhất 1 dòng sản phẩm", HttpStatus.BAD_REQUEST),
    SQ_EXPIRED("SQ_009", "Báo giá đã quá hạn hiệu lực (valid_until < hôm nay)", HttpStatus.CONFLICT),
    SQ_INVALID_STATUS_TRANSITION("SQ_010", "Chuyển trạng thái báo giá nhà cung cấp không hợp lệ", HttpStatus.CONFLICT),
    SQ_OPTIMISTIC_LOCK("SQ_011", "Báo giá đã được người khác cập nhật, vui lòng tải lại dữ liệu mới nhất", HttpStatus.CONFLICT),
    SQ_DUPLICATE_VARIANT_MIN_QTY("SQ_012", "Trùng SKU và bậc số lượng tối thiểu trong cùng báo giá", HttpStatus.BAD_REQUEST),
    SQ_ATTACHMENT_NOT_FOUND("SQ_013", "Không tìm thấy tệp đính kèm trên báo giá", HttpStatus.NOT_FOUND),
    SQ_INVALID_ATTACHMENT("SQ_014", "Tệp đính kèm không hợp lệ hoặc không đúng định dạng cho phép (PNG, JPEG, WEBP, PDF, XLS, XLSX)", HttpStatus.BAD_REQUEST),
    SQ_ATTACHMENT_TOO_LARGE("SQ_015", "Dung lượng tệp đính kèm vượt quá giới hạn cho phép (tối đa 10MB)", HttpStatus.PAYLOAD_TOO_LARGE),
    SQ_STORAGE_UNAVAILABLE("SQ_016", "Kho lưu trữ MinIO hiện chưa sẵn sàng", HttpStatus.SERVICE_UNAVAILABLE),

    // Quotation <-> PO Link errors (PR 5)
    PO_QUOTATION_NOT_ACCEPTED("PO_023", "Chỉ được tạo hoặc áp giá PO từ báo giá đã được chốt (ACCEPTED)", HttpStatus.CONFLICT),
    PO_QUOTATION_NO_LONGER_VALID("PO_024", "Báo giá liên kết đã hết hạn hiệu lực hoặc đã bị lưu trữ, không thể xác nhận PO", HttpStatus.CONFLICT),
    PO_QUOTATION_CURRENCY_UNSUPPORTED("PO_025", "Báo giá không sử dụng đơn vị tiền tệ VND chưa được hỗ trợ quy đổi sang PO", HttpStatus.BAD_REQUEST),
    PO_QUOTATION_ALREADY_LINKED("PO_026", "Báo giá này đã được sử dụng để tạo một đơn mua hàng chưa hủy", HttpStatus.CONFLICT),
    PO_QUOTATION_SUPPLIER_MISMATCH("PO_027", "Báo giá không thuộc cùng nhà cung cấp của đơn mua hàng", HttpStatus.BAD_REQUEST),
    PO_QUOTATION_NO_APPLICABLE_ITEMS("PO_028", "Không có sản phẩm nào đủ điều kiện áp giá từ báo giá (chưa map SKU hoặc chưa đạt MOQ)", HttpStatus.BAD_REQUEST),

    // Contract <-> PO errors (PR 7)
    PO_CONTRACT_NOT_EFFECTIVE("PO_029", "Hợp đồng nguyên tắc không còn hiệu lực tại thời điểm hiện tại (%s)", HttpStatus.CONFLICT),
    PO_CONTRACT_PRICE_LOCKED("PO_030", "Đơn mua hàng theo hợp đồng đã khóa đơn giá, không thể áp báo giá hoặc tự đổi giá", HttpStatus.CONFLICT),
    PO_CONTRACT_SKU_NOT_ALLOWED("PO_031", "SKU '%s' không nằm trong danh mục của hợp đồng nguyên tắc", HttpStatus.BAD_REQUEST),
    PO_CONTRACT_CAP_EXCEEDED("PO_032", "Đơn mua hàng vượt hạn mức hợp đồng nguyên tắc: %s", HttpStatus.CONFLICT),

    // Supplier Contract errors (PR 6)
    SC_NOT_FOUND("SC_001", "Không tìm thấy hợp đồng nguyên tắc với ID: %s", HttpStatus.NOT_FOUND),
    SC_INVALID_STATUS_TRANSITION("SC_002", "Trạng thái hợp đồng hiện tại không cho phép thực hiện thao tác này", HttpStatus.CONFLICT),
    SC_NOT_DRAFT("SC_003", "Chỉ được phép chỉnh sửa hoặc xóa tệp hợp đồng khi đang ở trạng thái Nháp (DRAFT)", HttpStatus.CONFLICT),
    SC_VERSION_CONFLICT("SC_004", "Hợp đồng đã bị thay đổi bởi phiên làm việc khác. Vui lòng tải lại.", HttpStatus.CONFLICT),
    SC_DUPLICATE_CONTRACT_NO("SC_005", "Số hợp đồng '%s' đã tồn tại cho nhà cung cấp này", HttpStatus.CONFLICT),
    SC_INVALID_DATE_RANGE("SC_006", "Ngày hết hiệu lực không được trước ngày bắt đầu hiệu lực", HttpStatus.BAD_REQUEST),
    SC_EXPIRED("SC_007", "Hợp đồng nguyên tắc đã hết hiệu lực, không thể kích hoạt hoặc gia hạn theo thao tác này", HttpStatus.CONFLICT),
    SC_VAT_RATE_REQUIRED("SC_008", "Bắt buộc nhập thuế suất VAT (%) khi chọn đơn giá đã bao gồm VAT", HttpStatus.BAD_REQUEST),
    SC_PAYMENT_TERMS_INVALID("SC_009", "Thông số điều khoản thanh toán không hợp lệ (%s)", HttpStatus.BAD_REQUEST),
    SC_CURRENCY_UNSUPPORTED("SC_010", "Hiện chỉ hỗ trợ hợp đồng bằng đơn vị tiền tệ VND", HttpStatus.BAD_REQUEST),
    SC_EMPTY_ITEMS("SC_011", "Hợp đồng phải có ít nhất một dòng sản phẩm kèm đơn giá", HttpStatus.BAD_REQUEST),
    SC_DUPLICATE_VARIANT_IN_ITEMS("SC_012", "Mỗi SKU chỉ được cấu hình đúng một dòng giá trong hợp đồng (%s)", HttpStatus.BAD_REQUEST),
    SC_CONTRACT_QTY_REQUIRED("SC_013", "Hợp đồng cam kết lấy đủ (COMMITTED) bắt buộc nhập số lượng cam kết (> 0) cho từng dòng hàng", HttpStatus.BAD_REQUEST),
    SC_ATTACHMENT_REQUIRED("SC_014", "Cần đính kèm ít nhất một bản hợp đồng đã ký (kind=CONTRACT) trước khi kích hoạt", HttpStatus.BAD_REQUEST),
    SC_OVERLAP_ACTIVE_CONTRACT("SC_015", "Đã tồn tại hợp đồng ACTIVE (%s) của cùng nhà cung cấp có trùng SKU trong khoảng thời gian hiệu lực", HttpStatus.CONFLICT),
    SC_TERMINATE_REASON_REQUIRED("SC_016", "Bắt buộc nhập lý do chấm dứt hợp đồng", HttpStatus.BAD_REQUEST),
    SC_AMENDMENT_NOT_ALLOWED("SC_017", "Phụ lục không hợp lệ: %s", HttpStatus.BAD_REQUEST),
    SC_ATTACHMENT_NOT_FOUND("SC_018", "Không tìm thấy tệp đính kèm hợp đồng", HttpStatus.NOT_FOUND),
    SC_FILE_TYPE_NOT_ALLOWED("SC_019", "Định dạng hoặc dung lượng tệp hợp đồng không hợp lệ", HttpStatus.BAD_REQUEST),
    SC_STORAGE_UNAVAILABLE("SC_020", "Kho lưu trữ MinIO hiện chưa sẵn sàng", HttpStatus.SERVICE_UNAVAILABLE),
    SC_QUOTATION_ALREADY_HAS_CONTRACT("SC_021", "Báo giá này đã được tạo hợp đồng (%s); vui lòng mở hợp đồng đó thay vì tạo mới", HttpStatus.CONFLICT),
    SC_CANNOT_DELETE_IN_USE("SC_022", "Hợp đồng đã có chứng từ hoặc lịch sử liên kết nên không thể xóa hẳn; vui lòng dùng Lưu trữ", HttpStatus.CONFLICT),
    SC_SIGNATURE_INFO_REQUIRED("SC_023", "Vui lòng xác nhận Số hợp đồng và Ngày ký trước khi kích hoạt", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus status;
}