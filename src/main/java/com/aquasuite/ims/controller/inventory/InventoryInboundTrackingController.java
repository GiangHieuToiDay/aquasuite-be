package com.aquasuite.ims.controller.inventory;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.inventory.response.InventoryInboundKpiResponse;
import com.aquasuite.ims.dto.inventory.response.ReadableStockMovementResponse;
import com.aquasuite.ims.dto.inventory.response.VariantInboundDetailResponse;
import com.aquasuite.ims.dto.inventory.response.VariantInboundSummaryResponse;
import com.aquasuite.ims.service.inventory.InventoryInboundTrackingService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * API chỉ đọc bổ trợ cho màn Quản lý Tồn kho (UC-17.1): trả lời câu hỏi "sắp có thêm bao nhiêu hàng
 * và có cần đặt mua không".
 *
 * Ghép dữ liệu tồn kho với đơn mua (PO) và phiếu nhập kho (GRN) để cung cấp:
 *   - 4 thẻ KPI đầu trang (cần đặt, đang về, PO trễ hẹn, đang giữ).
 *   - Cột "Đang về (PO)" và gợi ý hành động trên từng dòng SKU.
 *   - Tab tiến độ đơn mua và tab lịch sử thẻ kho dễ đọc trong hộp Chi tiết.
 *
 * Tách khỏi {@link InventoryController} để phần tồn kho lõi (UC-17.1/17.2) không phụ thuộc vào
 * module mua hàng; dữ liệu PO được lấy qua hợp đồng truy vấn của Purchasing, không JOIN chéo domain.
 *
 * Quyền đặt ở mức class: Chủ cửa hàng và Kế toán. Mọi endpoint đều chỉ đọc.
 */
@RestController
@RequestMapping("/api/v1/inventory/inbound-tracking")
@PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
@RequiredArgsConstructor
public class InventoryInboundTrackingController {

    /** Nghiệp vụ theo dõi hàng đang về và lịch sử thẻ kho dễ đọc. */
    private final InventoryInboundTrackingService inboundTrackingService;

    /**
     * Lấy số liệu 4 thẻ KPI ở đầu trang Quản lý Tồn kho, tính trên toàn kho chính.
     *
     * @return tổng SKU, số SKU cần đặt, số SKU/lượng đang về, số PO mở và trễ hẹn, số SKU/lượng đang giữ
     */
    @GetMapping("/kpi-overview")
    public ResponseEntity<ApiResponse<InventoryInboundKpiResponse>> getKpiOverview() {
        InventoryInboundKpiResponse response = inboundTrackingService.getKpiOverview();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lấy tóm tắt hàng đang về và gợi ý hành động cho các SKU đang hiển thị trên bảng tồn kho.
     * FE gửi danh sách variantId của trang hiện tại (tối đa 100) thay vì tính cho toàn kho.
     *
     * @param variantIds các mã biến thể đang hiển thị
     * @return map variantId → lượng đang về, số PO mở, ngày hẹn gần nhất, gợi ý hành động, số lượng còn thiếu
     */
    @GetMapping("/summaries")
    public ResponseEntity<ApiResponse<Map<UUID, VariantInboundSummaryResponse>>> getInboundSummaries(
            @RequestParam(required = false) List<UUID> variantIds) {
        Map<UUID, VariantInboundSummaryResponse> response = inboundTrackingService.getInboundSummaries(variantIds);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Xem tiến độ các đơn mua (PO) và các đợt phiếu nhập kho (GRN) của một SKU — tab "Đơn mua" trong hộp Chi tiết.
     *
     * @param variantId        mã biến thể
     * @param includeCompleted true để xem cả PO đã nhận đủ; mặc định chỉ PO còn mở
     * @return tồn hiện tại của SKU và danh sách PO kèm số đã đặt, đã nhận, còn thiếu, trễ hẹn
     */
    @GetMapping("/variants/{variantId}/purchase-orders")
    public ResponseEntity<ApiResponse<VariantInboundDetailResponse>> getVariantPurchaseOrders(
            @PathVariable UUID variantId,
            @RequestParam(required = false, defaultValue = "false") boolean includeCompleted) {
        VariantInboundDetailResponse response =
                inboundTrackingService.getVariantPurchaseOrders(variantId, includeCompleted);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Xem lịch sử thẻ kho dễ đọc của một SKU — tab "Lịch sử thẻ kho" trong hộp Chi tiết.
     * Loại biến động được đổi sang tiếng Việt, ghi chú được làm sạch JSON kỹ thuật và gắn mã chứng từ
     * (PO / GRN / đơn bán).
     *
     * @param variantId mã biến thể
     * @param group     nhóm lọc tùy chọn: ALL (mặc định) | INBOUND | OUTBOUND | ADJUSTMENT
     * @param pageable  trang và kích thước; mặc định 20 dòng mới nhất trước
     * @return trang các biến động đã chuyển sang dạng dễ đọc
     */
    @GetMapping("/variants/{variantId}/movements")
    public ResponseEntity<ApiResponse<Page<ReadableStockMovementResponse>>> getReadableMovements(
            @PathVariable UUID variantId,
            @RequestParam(required = false, defaultValue = "ALL") String group,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<ReadableStockMovementResponse> response =
                inboundTrackingService.getReadableMovements(variantId, group, pageable);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
