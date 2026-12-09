package com.aquasuite.ims.controller.inventory;

import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.StockReservationService;
import com.aquasuite.ims.dto.inventory.response.SkuReservationStock;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.entity.inventory.StockMovement;
import com.aquasuite.ims.dto.inventory.request.ManualStockAdjustRequest;
import com.aquasuite.ims.dto.inventory.request.UpdateInventoryThresholdRequest;
import com.aquasuite.ims.dto.inventory.response.InventoryListItemResponse;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * API Tra cứu tồn kho (UC-17.1) và Cấu hình ngưỡng tồn an toàn (UC-17.2) — tên cũ trong code: UC-31.
 *
 * Đây là cửa vào HTTP của màn "Quản lý Tồn kho" ({@code /app/inventory}). Mọi nghiệp vụ nằm ở
 * {@link InventoryService}; controller chỉ kiểm tra quyền, nhận tham số và bọc kết quả vào {@link ApiResponse}.
 *
 * Phân quyền:
 *   - Tra cứu (danh sách, tồn thấp, chi tiết SKU, thẻ kho): Chủ cửa hàng và Kế toán (UC-17.1).
 *   - Cấu hình ngưỡng (UC-17.2) và điều chỉnh tồn thủ công: chỉ Chủ cửa hàng.
 *
 * UC-17.1 chỉ đọc; UC-17.2 chỉ đổi ngưỡng min/max. Cả hai không làm thay đổi tồn vật lý
 * (việc đó thuộc nhập kho, xuất kho, điều chỉnh, kiểm kê).
 *
 * Số liệu "hàng đang về từ đơn mua" và thẻ KPI nằm ở {@link InventoryInboundTrackingController}.
 */
@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {

    /** Nghiệp vụ tồn kho: tra cứu, cấu hình ngưỡng, điều chỉnh tồn. */
    private final InventoryService inventoryService;
    /** Đọc số lượng đang giữ hàng theo SKU (UC36). */
    private final StockReservationService stockReservationService;
    /** Lấy người dùng đang đăng nhập để ghi nhận người thao tác. */
    private final IamQueryService iamApi;

    /**
     * UC-17.1 — Tra cứu danh sách tồn kho có phân trang và lọc (bảng chính của màn Quản lý Tồn kho).
     * Mỗi dòng trả về tồn thực tế, đang giữ, khả dụng, ngưỡng min/max và trạng thái đã được tính sẵn.
     *
     * @param keyword      từ khóa theo mã SKU hoặc tên sản phẩm (tùy chọn)
     * @param status       lọc theo trạng thái IN_STOCK | LOW_STOCK | OUT_OF_STOCK (tùy chọn; giá trị lạ bị bỏ qua)
     * @param lowStockOnly chỉ lấy SKU có ngưỡng min > 0 và khả dụng ≤ min (mặc định false)
     * @param pageable     trang (0-based), kích thước và sắp xếp; mặc định 20 dòng, mới cập nhật trước
     * @return trang các dòng tồn kho đã gắn thông tin SKU
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<Page<InventoryListItemResponse>>> searchInventory(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "false") boolean lowStockOnly,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<InventoryListItemResponse> page = inventoryService.searchInventory(keyword, status, lowStockOnly, pageable);
        return ResponseEntity.ok(ApiResponse.ok(page));
    }

    /**
     * UC-17.1 — Danh sách SKU đang ở mức tồn thấp trên toàn kho (phục vụ giám sát và cảnh báo, ví dụ dashboard).
     * Dùng cùng định nghĩa "tồn thấp" với bộ lọc {@code lowStockOnly} của {@link #searchInventory}.
     *
     * @param pageable trang, kích thước và sắp xếp
     * @return trang các SKU tồn thấp
     */
    @GetMapping("/low-stock")
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<Page<InventoryListItemResponse>>> getLowStock(
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<InventoryListItemResponse> page = inventoryService.getLowStockItems(pageable);
        return ResponseEntity.ok(ApiResponse.ok(page));
    }

    /**
     * UC-17.1 — Xem tồn kho chi tiết của một SKU (biến thể).
     *
     * @param variantId mã biến thể cần xem
     * @return tồn thực tế, đang giữ, khả dụng và ngưỡng của SKU
     * @throws AppException INV_001 nếu SKU chưa có dòng tồn kho
     */
    @GetMapping("/{variantId}")
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<StockSummaryDto>> getStockSummary(@PathVariable UUID variantId) {
        StockSummaryDto summary = inventoryService.getInventoryByVariantId(variantId);
        return ResponseEntity.ok(ApiResponse.ok(summary));
    }

    /**
     * UC-17.1 — Lịch sử thẻ kho dạng thô (bảng {@code stock_movements}) của một SKU, mới nhất trước.
     *
     * FE dùng API dễ đọc {@code /inbound-tracking/variants/{id}/movements} làm nguồn chính;
     * API này là đường dự phòng khi API dễ đọc bị lỗi.
     *
     * @param variantId mã biến thể
     * @param pageable  trang và kích thước; mặc định 20 dòng theo {@code createdAt} giảm dần
     * @return trang các biến động tồn kho
     */
    @GetMapping("/{variantId}/movements")
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<Page<StockMovement>>> getStockMovements(
            @PathVariable UUID variantId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<StockMovement> movements = inventoryService.getMovementsByVariantId(variantId, pageable);
        return ResponseEntity.ok(ApiResponse.ok(movements));
    }

    /**
     * UC-17.2 — Cấu hình ngưỡng tồn an toàn (tối thiểu/tối đa) của một SKU. Chỉ Chủ cửa hàng.
     *
     * Kiểm tra từng trường (min bắt buộc, ≥ 0, tối đa 2 chữ số thập phân) do {@code @Valid} thực hiện;
     * quy tắc "max ≥ min" (GBR-TH-01) được kiểm tra trong service.
     *
     * @param variantId mã biến thể cần đặt ngưỡng
     * @param request   ngưỡng min và max mới (max = null nghĩa là không giới hạn trên)
     * @return tồn kho của SKU sau khi đổi ngưỡng
     * @throws AppException INV_018 nếu ngưỡng không hợp lệ, INV_001 nếu SKU chưa có dòng tồn kho
     */
    @PatchMapping("/{variantId}/threshold")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ApiResponse<StockSummaryDto>> updateThreshold(
            @PathVariable UUID variantId,
            @Valid @RequestBody UpdateInventoryThresholdRequest request) {
        // Ghi nhận người thao tác để lưu vào nhật ký thay đổi ngưỡng.
        UUID actorUserId = iamApi.getCurrentUserId();
        StockSummaryDto updated = inventoryService.updateThreshold(
                variantId, request.minimumQty(), request.maximumQty(), actorUserId);
        return ResponseEntity.ok(ApiResponse.ok(updated, "Cập nhật ngưỡng tồn kho an toàn thành công."));
    }

    /**
     * Điều chỉnh tồn kho thủ công có lý do (ngoài phạm vi UC-17.1/17.2). Chỉ Chủ cửa hàng.
     * Số dương ghi phiếu ADJUSTMENT_IN, số âm ghi phiếu ADJUSTMENT_OUT vào thẻ kho.
     *
     * @param request SKU, số lượng chênh lệch và lý do
     * @return phản hồi rỗng khi điều chỉnh thành công
     */
    @PostMapping("/adjust")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ApiResponse<Void>> manualAdjustStock(@Valid @RequestBody ManualStockAdjustRequest request) {
        UUID actorUserId = iamApi.getCurrentUserId();
        inventoryService.manualAdjustStock(request.variantId(), request.deltaQty(), request.reason(), actorUserId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Điều chỉnh tồn kho thành công"));
    }

    /**
     * UC36 — Xem số lượng đang giữ và còn khả dụng của một SKU theo từng kho (chỉ đọc).
     * Quyền được kiểm tra trực tiếp trong method thay vì {@code @PreAuthorize}.
     *
     * @param variantId mã biến thể
     * @return số lượng giữ hàng theo kho
     * @throws AppException ACCESS_DENIED nếu người dùng không thuộc các vai trò được phép
     */
    @GetMapping("/stock-reservations/variants/{variantId}")
    public ApiResponse<List<SkuReservationStock>> stockReservationsByVariant(@PathVariable UUID variantId) {
        // Chỉ Chủ cửa hàng, quản trị và nhân viên bán hàng được xem số đang giữ.
        var actor = iamApi.getCurrentUser();
        if (actor == null || actor.id() == null || actor.roles() == null || actor.roles().stream()
                .noneMatch(Set.of("SHOP_OWNER", "ADMIN", "SUPER_ADMIN", "SALES_STAFF")::contains)) {
            throw new AppException(CommonErrorCode.ACCESS_DENIED);
        }
        return ApiResponse.ok(stockReservationService.stockByVariant(variantId));
    }
}
