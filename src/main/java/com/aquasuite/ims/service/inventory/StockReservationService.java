package com.aquasuite.ims.service.inventory;

import com.aquasuite.ims.dto.inventory.response.SkuReservationStock;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Quản lý mục tiêu giữ hàng theo dòng đơn trên các kho.
 * Bên gọi kiểm tra điều kiện đơn, mức cọc và quyền thực hiện trước khi ghi tồn.
 */
public interface StockReservationService {
    /**
     * Giữ hàng theo dòng trong giới hạn tồn khả dụng.
     *
     * @param command lệnh giữ hàng theo dòng đơn và kho
     * @return bản ghi giữ hàng sau khi phân bổ
     */
    Reservation reserve(Reserve command);
    /**
     * Giữ sau cọc khi tổng tồn giữ đã khớp với sổ giữ theo dòng.
     *
     * @param command lệnh giữ hàng theo dòng đơn và kho
     * @return bản ghi giữ hàng sau khi phân bổ
     */
    Reservation reserveForDeposit(Reserve command);
    /**
     * Giữ cho đơn hoãn giữ đến khi đủ cọc. Phần tồn giữ tổng hợp từ luồng khác vẫn được loại khỏi tồn khả dụng.
     *
     * @param command lệnh giữ hàng theo dòng đơn và kho
     * @return bản ghi giữ hàng sau khi phân bổ
     */
    Reservation reserveDeferredDeposit(Reserve command);
    /**
     * Giải phóng số lượng đang giữ về tồn khả dụng.
     *
     * @param command lệnh nhả hàng gồm bản ghi, số lượng và lý do
     * @return bản ghi giữ hàng sau khi nhả
     */
    Reservation release(Release command);
    /**
     * Đồng bộ mục tiêu giữ theo dòng đơn đã chỉnh sửa.
     *
     * @param requestId mã thao tác đồng bộ
     * @param orderId mã định danh đơn hàng
     * @param orderItemId mã dòng đơn
     * @param variantId mã biến thể hàng
     * @param targetActiveQty mục tiêu gồm lượng đang giữ và đã xuất
     * @param reason lý do đồng bộ
     * @param actorId mã người thực hiện
     */
    void syncOrderLineTarget(UUID requestId, UUID orderId, UUID orderItemId, UUID variantId,
                             BigDecimal targetActiveQty, String reason, UUID actorId);
    /**
     * Đọc các bản ghi giữ hàng theo đơn.
     *
     * @param orderId mã định danh đơn hàng
     * @return danh sách giữ hàng theo dòng và kho
     */
    List<Reservation> findByOrder(UUID orderId);
    /**
     * Đọc lịch sử thao tác của một bản ghi giữ hàng.
     *
     * @param reservationId mã bản ghi giữ hàng
     * @return danh sách thao tác đã ghi
     */
    List<Activity> history(UUID reservationId);
    /**
     * Đọc tồn theo từng kho của một biến thể.
     *
     * @param variantId mã biến thể hàng
     * @return số lượng tồn, đang giữ và khả dụng theo kho
     */
    List<SkuReservationStock> stockByVariant(UUID variantId);

    record Reserve(UUID requestId, UUID orderId, UUID orderItemId, UUID variantId,
                   String warehouseCode, BigDecimal requestedQty, UUID actorId) {}
    record Release(UUID requestId, UUID reservationId, BigDecimal quantity, String reason, UUID actorId) {}
    record Reservation(UUID reservationId, UUID orderId, UUID orderItemId, UUID variantId,
                       String warehouseCode, BigDecimal requestedQty, BigDecimal heldQty,
                       BigDecimal consumedQty, BigDecimal releasedQty, BigDecimal waitingQty) {
        /**
         * Xác định trạng thái hiện tại từ các lượng đang giữ, đang chờ và đã tiêu thụ.
         *
         * @return trạng thái của bản ghi giữ hàng
         */
        @JsonProperty(value = "status", access = JsonProperty.Access.READ_ONLY)
        public String status() {
            if (heldQty.signum() > 0) return "HELD";
            if (waitingQty.signum() > 0) return "WAITING";
            if (consumedQty.signum() > 0) return "CONSUMED";
            return "RELEASED";
        }
    }
    record Activity(UUID requestId, UUID reservationId, String action, BigDecimal heldBefore,
                    BigDecimal heldAfter, UUID actorId, String reason, Instant createdAt) {}
}
