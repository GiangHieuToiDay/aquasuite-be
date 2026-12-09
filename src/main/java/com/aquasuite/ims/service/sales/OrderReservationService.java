package com.aquasuite.ims.service.sales;

import com.aquasuite.ims.dto.sales.request.OrderStockReservationRequest;
import com.aquasuite.ims.dto.sales.response.OrderStockReservationView;
import com.aquasuite.ims.dto.sales.response.ReservationManagementView;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;

import java.util.List;
import java.util.UUID;

/**
 * Service quản lý giữ hàng tồn kho và giải phóng giữ hàng hợp nhất.
 */
public interface OrderReservationService {
    /**
     * Đăng ký mục tiêu giữ theo các dòng đã lưu của đơn.
     *
     * @param order đơn hàng đã được tạo
     * @param source các dòng và số lượng của đơn
     * @param actorId mã người thực hiện
     */
    void registerConvertedOrder(Order order, List<OrderItem> source, UUID actorId);
    /**
     * Kiểm tra đơn đã có mục tiêu giữ được lưu chưa.
     *
     * @param orderId mã định danh đơn hàng
     * @return true nếu đơn đã có mục tiêu giữ
     */
    boolean hasSelection(UUID orderId);
    /**
     * Đọc tiến độ cọc và giữ hàng.
     *
     * @param orderId mã định danh đơn hàng
     * @return trạng thái giữ hàng của đơn
     */
    OrderStockReservationView get(UUID orderId);
    /**
     * Lưu hoặc đối chiếu mục tiêu giữ và phân bổ khi đủ cọc.
     *
     * @param orderId mã định danh đơn hàng
     * @param request các dòng, kho và mã yêu cầu
     * @param isSynchronize true để đồng bộ theo mục tiêu đã lưu
     * @return trạng thái giữ hàng của đơn
     */
    OrderStockReservationView apply(UUID orderId, OrderStockReservationRequest request, boolean isSynchronize);
    /**
     * Đối chiếu mục tiêu giữ với số lượng hiện tại của đơn.
     *
     * @param orderId mã định danh đơn hàng
     * @return trạng thái giữ hàng của đơn
     */
    OrderStockReservationView reconcile(UUID orderId);
    /**
     * Đồng bộ mục tiêu giữ khi các dòng đơn thay đổi.
     *
     * @param order đơn hàng sau chỉnh sửa
     * @param actorId mã người thực hiện
     */
    void synchronizeAmendedOrder(Order order, UUID actorId);
    /**
     * Phân bổ tồn theo mục tiêu đã đăng ký khi đơn đạt mức cọc.
     *
     * @param orderId mã định danh đơn hàng
     * @param operationId mã tác vụ phân bổ
     */
    void allocateAutomatically(UUID orderId, UUID operationId);
    /**
     * Đọc lịch sử giữ hàng và quyết định giải phóng.
     *
     * @param orderId mã định danh đơn hàng
     * @return dữ liệu lịch sử giữ hàng
     */
    ReservationManagementView history(UUID orderId);
    /**
     * Giải phóng phần giữ theo quyết định giảm hoặc hủy đã duyệt.
     *
     * @param orderId mã định danh đơn hàng
     * @param requestId mã quyết định đã duyệt
     * @param reason lý do từ hợp đồng gọi, xử lý thực tế dùng thông tin quyết định
     * @return kết quả giải phóng theo từng dòng
     */
    ReservationManagementView.ReleaseResult release(UUID orderId, UUID requestId, String reason);
}
