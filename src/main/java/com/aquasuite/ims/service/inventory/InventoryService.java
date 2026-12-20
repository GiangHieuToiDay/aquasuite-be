package com.aquasuite.ims.service.inventory;

import com.aquasuite.ims.dto.inventory.command.StockAdjustCommand;
import com.aquasuite.ims.dto.inventory.command.StockDispatchCommand;
import com.aquasuite.ims.dto.inventory.response.GoodsReceiptSummaryDto;
import com.aquasuite.ims.dto.inventory.response.InventoryListItemResponse;
import com.aquasuite.ims.dto.inventory.response.StockDispatchResult;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.dto.inventory.response.VariantInventoryUsage;
import com.aquasuite.ims.entity.inventory.StockMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Dịch vụ tồn kho dùng chung của hệ thống.
 *
 * Gồm hai nhóm method:
 *   - Nghiệp vụ màn Quản lý Tồn kho (UC-16.1 tra cứu, UC-16.2 cấu hình ngưỡng, điều chỉnh thủ công):
 *       được {@code InventoryController} gọi.
 *   - Cổng dùng chung cho module khác (Sales, Catalog, Purchasing, Fulfillment, Kiểm kê):
 *       đọc tồn, giữ/nhả hàng, cộng/trừ tồn vật lý, khởi tạo hoặc xóa dòng tồn của SKU.
 *
 * Công thức chung: khả dụng = tồn thực tế − đang giữ.
 */
public interface InventoryService {

    // ── Nghiệp vụ màn Quản lý Tồn kho (UC-16.1 / UC-16.2) ────────────────────

    /**
     * UC-16.1 — Lấy tồn kho chi tiết của một SKU.
     *
     * @param variantId mã biến thể
     * @return tồn thực tế, đang giữ, khả dụng và ngưỡng
     * @throws com.aquasuite.ims.exception.AppException INV_001 nếu SKU chưa có dòng tồn kho
     */
    StockSummaryDto getInventoryByVariantId(UUID variantId);

    /**
     * UC-16.1 — Lịch sử thẻ kho dạng thô của một SKU, mới nhất trước.
     *
     * @param variantId mã biến thể
     * @param pageable  trang và kích thước
     * @return trang các biến động tồn kho
     */
    Page<StockMovement> getMovementsByVariantId(UUID variantId, Pageable pageable);

    /**
     * UC-16.1 — Tra cứu danh sách tồn kho theo từ khóa, trạng thái và cờ tồn thấp, có phân trang.
     *
     * @param keyword      từ khóa theo mã SKU hoặc tên sản phẩm; null hoặc rỗng là không lọc
     * @param status       IN_STOCK | LOW_STOCK | OUT_OF_STOCK; giá trị lạ được coi như không lọc
     * @param lowStockOnly true để chỉ lấy SKU có min > 0 và khả dụng ≤ min
     * @param pageable     trang, kích thước và sắp xếp
     * @return trang các dòng tồn kho đã gắn thông tin SKU và trạng thái
     */
    Page<InventoryListItemResponse> searchInventory(String keyword, String status, boolean lowStockOnly, Pageable pageable);

    /**
     * UC-16.1 — Danh sách SKU tồn thấp trên toàn kho (dùng cho cảnh báo và dashboard).
     *
     * @param pageable trang, kích thước và sắp xếp
     * @return trang các SKU tồn thấp
     */
    Page<InventoryListItemResponse> getLowStockItems(Pageable pageable);

    /**
     * UC-16.2 — Đặt ngưỡng tồn tối thiểu/tối đa của một SKU; không đổi tồn thực tế và số đang giữ.
     *
     * @param variantId   mã biến thể
     * @param minimumQty  ngưỡng tối thiểu, bắt buộc và ≥ 0
     * @param maximumQty  ngưỡng tối đa, null nghĩa là không giới hạn; nếu có phải ≥ minimumQty
     * @param actorUserId người thực hiện (dùng cho nhật ký)
     * @return tồn kho của SKU sau khi đổi ngưỡng
     * @throws com.aquasuite.ims.exception.AppException INV_018 nếu ngưỡng sai, INV_001 nếu không có dòng tồn
     */
    StockSummaryDto updateThreshold(UUID variantId, BigDecimal minimumQty, BigDecimal maximumQty, UUID actorUserId);

    /**
     * Điều chỉnh tồn thủ công có lý do: số dương ghi ADJUSTMENT_IN, số âm ghi ADJUSTMENT_OUT.
     *
     * @param variantId   mã biến thể
     * @param deltaQty    số lượng chênh lệch, khác 0
     * @param reason      lý do điều chỉnh
     * @param actorUserId người thực hiện
     */
    void manualAdjustStock(UUID variantId, BigDecimal deltaQty, String reason, UUID actorUserId);

    // ── Cổng dùng chung cho các module khác ─────────────────────────────────

    /**
     * Xuất kho theo lệnh của module giao hàng; phải chạy trong transaction của bên gọi.
     *
     * @param command thông tin xuất kho
     * @return kết quả xuất kho
     */
    StockDispatchResult issue(StockDispatchCommand command);

    /**
     * Đọc tồn của một SKU, không báo lỗi khi chưa có dòng tồn.
     *
     * @param variantId mã biến thể
     * @return tồn kho nếu có
     */
    Optional<StockSummaryDto> getStockSummary(UUID variantId);

    /**
     * Đọc tồn của nhiều SKU cùng lúc (mọi kho).
     *
     * @param variantIds các mã biến thể
     * @return map variantId → tồn kho
     */
    Map<UUID, StockSummaryDto> getStockSummaries(Collection<UUID> variantIds);

    /**
     * Đọc tồn của nhiều SKU trong một kho cụ thể.
     *
     * @param variantIds    các mã biến thể
     * @param warehouseCode mã kho
     * @return map variantId → tồn kho
     */
    Map<UUID, StockSummaryDto> getStockSummaries(Collection<UUID> variantIds, String warehouseCode);

    /**
     * Đơn giá nhập gần nhất của nhiều SKU, lấy từ phiếu nhập kho đã xác nhận.
     *
     * @param variantIds các mã biến thể
     * @return map variantId → đơn giá; không có khóa nếu SKU chưa từng nhập kho có giá
     */
    Map<UUID, BigDecimal> getLatestReceiptCosts(Collection<UUID> variantIds);

    /**
     * Kiểm tra SKU có đủ hàng khả dụng cho số lượng yêu cầu không.
     *
     * @param variantId   mã biến thể
     * @param requiredQty số lượng cần
     * @return true nếu khả dụng ≥ số lượng cần (hoặc số lượng cần ≤ 0)
     */
    boolean checkAvailability(UUID variantId, BigDecimal requiredQty);

    /**
     * Giữ hàng cho đơn: cộng vào số đang giữ sau khi kiểm tra đủ khả dụng.
     *
     * @param variantId mã biến thể
     * @param qty       số lượng giữ
     */
    void reserveStock(UUID variantId, BigDecimal qty);

    /**
     * Nhả hàng đang giữ: trừ khỏi số đang giữ, không để âm.
     *
     * @param variantId mã biến thể
     * @param qty       số lượng nhả
     */
    void releaseReservedStock(UUID variantId, BigDecimal qty);

    /**
     * Cộng/trừ tồn thực tế và ghi một dòng thẻ kho (nhập kho, xuất kho, điều chỉnh, kiểm kê).
     *
     * @param command thông tin biến động: SKU, số lượng, loại, chứng từ, ghi chú
     */
    void adjustPhysicalStock(StockAdjustCommand command);

    /**
     * Tạo dòng tồn bằng 0 ở kho chính cho SKU mới (nếu chưa có).
     *
     * @param variantId mã biến thể
     */
    void initializeMainWarehouseInventory(UUID variantId);

    /**
     * Thống kê mức sử dụng tồn kho của SKU để quyết định có xóa được biến thể không.
     *
     * @param variantId mã biến thể
     * @return tồn, đang giữ, số dòng thẻ kho và số dòng kiểm kê
     */
    VariantInventoryUsage getVariantDeletionUsage(UUID variantId);

    /**
     * Như {@link #getVariantDeletionUsage(UUID)} nhưng khóa các dòng tồn trước khi đọc.
     *
     * @param variantId mã biến thể
     * @return mức sử dụng tồn kho của SKU
     */
    VariantInventoryUsage lockAndGetVariantDeletionUsage(UUID variantId);

    /**
     * Xóa dòng tồn của SKU khi tồn, đang giữ, thẻ kho và kiểm kê đều trống.
     *
     * @param variantId mã biến thể
     */
    void deleteEmptyVariantInventory(UUID variantId);

    /**
     * Kiểm tra đơn mua có phiếu nhập kho nháp không.
     *
     * @param purchaseOrderId mã đơn mua
     * @return true nếu có phiếu DRAFT
     */
    boolean hasDraftGoodsReceipt(UUID purchaseOrderId);

    /**
     * Kiểm tra đơn mua có phiếu nhập kho đã xác nhận không.
     *
     * @param purchaseOrderId mã đơn mua
     * @return true nếu có phiếu CONFIRMED
     */
    boolean hasConfirmedGoodsReceipt(UUID purchaseOrderId);

    /**
     * Danh sách phiếu nhập kho của một đơn mua.
     *
     * @param purchaseOrderId mã đơn mua
     * @return tóm tắt các phiếu nhập
     */
    List<GoodsReceiptSummaryDto> getReceiptsByPurchaseOrderId(UUID purchaseOrderId);
}
