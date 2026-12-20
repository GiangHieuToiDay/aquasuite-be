package com.aquasuite.ims.service.inventory.impl;

import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.dto.inventory.response.GoodsReceiptSummaryDto;
import com.aquasuite.ims.enums.inventory.MovementType;
import com.aquasuite.ims.dto.inventory.command.StockAdjustCommand;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.dto.inventory.response.VariantInventoryUsage;
import com.aquasuite.ims.event.inventory.InventoryThresholdChangedEvent;
import com.aquasuite.ims.event.inventory.LowStockAlertEvent;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.entity.inventory.StockMovement;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.exception.inventory.InventoryErrorCode;
import com.aquasuite.ims.dto.inventory.response.InventoryListItemResponse;
import com.aquasuite.ims.repository.inventory.GoodsReceiptRepository;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.StockCountItemRepository;
import com.aquasuite.ims.repository.inventory.StockMovementRepository;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.exception.AppException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Triển khai {@link InventoryService}: nghiệp vụ tồn kho dùng chung.
 *
 * Phần 1 (cổng facade) phục vụ các module khác: đọc tồn, giữ/nhả hàng, cộng/trừ tồn vật lý.
 * Phần 2 phục vụ màn Quản lý Tồn kho: UC-16.1 (tra cứu, thẻ kho, tồn thấp) và UC-16.2 (cấu hình ngưỡng).
 *
 * Quy tắc dùng trong phần 2:
 *   - GBR-IV-01: khả dụng = tồn thực tế − đang giữ ({@link Inventory#getAvailableQty()}).
 *   - GBR-IV-02: Hết hàng khi khả dụng ≤ 0; Sắp hết khi min > 0 và khả dụng ≤ min; còn lại là Còn hàng
 *       ({@link #computeStatus(Inventory)}).
 *   - GBR-TH-01: ngưỡng tối đa (nếu có) phải ≥ ngưỡng tối thiểu ({@link #validateThreshold}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryServiceImpl implements InventoryService {

    /** Đọc, khóa và lưu dòng tồn kho ({@code inventories}). */
    private final InventoryRepository inventoryRepository;
    /** Đọc và ghi thẻ kho ({@code stock_movements}). */
    private final StockMovementRepository stockMovementRepository;
    /** Đếm dòng kiểm kê khi xét xóa SKU. */
    private final StockCountItemRepository stockCountItemRepository;
    /** Tra cứu phiếu nhập kho theo đơn mua. */
    private final GoodsReceiptRepository goodsReceiptRepository;
    /** Phát sự kiện thay đổi ngưỡng và cảnh báo tồn thấp. */
    private final ApplicationEventPublisher eventPublisher;
    /** Lấy người dùng đang đăng nhập. */
    private final IamQueryService iamApi;
    /** Lấy mã SKU, tên sản phẩm, đơn vị từ module Catalog (không JOIN chéo domain). */
    private final CatalogLookupService catalogApi;
    /** Xử lý xuất kho; lấy lười để tránh phụ thuộc vòng. */
    private final org.springframework.beans.factory.ObjectProvider<InventoryDispatchService> dispatchService;

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public com.aquasuite.ims.dto.inventory.response.StockDispatchResult issue(
            com.aquasuite.ims.dto.inventory.command.StockDispatchCommand command) {
        return dispatchService.getObject().issue(command);
    }

    // =========================================================================
    // 1. CỔNG FACADE PUBLIC DÀNH CHO CÁC MODULE KHÁC
    // =========================================================================

    @Override
    @Transactional(readOnly = true)
    public Optional<StockSummaryDto> getStockSummary(UUID variantId) {
        if (variantId == null) return Optional.empty();
        return inventoryRepository.findByVariantId(variantId).map(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, StockSummaryDto> getStockSummaries(Collection<UUID> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) return Collections.emptyMap();
        return inventoryRepository.findByVariantIdIn(variantIds).stream()
                .map(this::toDto)
                .collect(Collectors.toMap(StockSummaryDto::variantId, Function.identity(), (a, b) -> a));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, StockSummaryDto> getStockSummaries(Collection<UUID> variantIds, String warehouseCode) {
        if (variantIds == null || variantIds.isEmpty() || warehouseCode == null || warehouseCode.isBlank()) {
            return Collections.emptyMap();
        }
        return inventoryRepository.findByVariantIdInAndWarehouseCode(variantIds, warehouseCode.trim()).stream()
                .map(this::toDto)
                .collect(Collectors.toMap(StockSummaryDto::variantId, Function.identity()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> getLatestReceiptCosts(Collection<UUID> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) return Collections.emptyMap();
        return goodsReceiptRepository.findLatestReceiptCosts(variantIds).stream()
                .collect(Collectors.toMap(GoodsReceiptRepository.LatestReceiptCost::getVariantId,
                        GoodsReceiptRepository.LatestReceiptCost::getUnitCost));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean checkAvailability(UUID variantId, BigDecimal requiredQty) {
        if (requiredQty == null || requiredQty.compareTo(BigDecimal.ZERO) <= 0) return true;
        return inventoryRepository.findByVariantId(variantId)
                .map(inv -> inv.getAvailableQty().compareTo(requiredQty) >= 0)
                .orElse(false);
    }

    @Override
    @Transactional
    public void reserveStock(UUID variantId, BigDecimal qty) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) return;

        Inventory inv = inventoryRepository.findByVariantIdForUpdate(variantId)
                .orElseThrow(() -> new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, variantId));

        if (inv.getAvailableQty().compareTo(qty) < 0) {
            throw new AppException(InventoryErrorCode.INSUFFICIENT_AVAILABLE_STOCK, qty, inv.getAvailableQty());
        }

        BigDecimal currentReserved = inv.getReservedQty() != null ? inv.getReservedQty() : BigDecimal.ZERO;
        inv.setReservedQty(currentReserved.add(qty));
        inventoryRepository.save(inv);

        if (inv.isLowStock()) {
            eventPublisher.publishEvent(new LowStockAlertEvent(
                    inv.getVariantId(), inv.getOnHandQty(), inv.getAvailableQty(), inv.getMinimumQty()
            ));
        }
    }

    @Override
    @Transactional
    public void releaseReservedStock(UUID variantId, BigDecimal qty) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) return;

        Inventory inv = inventoryRepository.findByVariantIdForUpdate(variantId)
                .orElseThrow(() -> new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, variantId));

        BigDecimal currentReserved = inv.getReservedQty() != null ? inv.getReservedQty() : BigDecimal.ZERO;
        inv.setReservedQty(currentReserved.subtract(qty).max(BigDecimal.ZERO));
        inventoryRepository.save(inv);
    }

    @Override
    @Transactional
    public void adjustPhysicalStock(StockAdjustCommand command) {
        if (command == null || command.variantId() == null) return;
        BigDecimal deltaQty = command.deltaQty();
        if (deltaQty == null || deltaQty.compareTo(BigDecimal.ZERO) == 0) return;

        // 1. Lock dòng inventory của SKU để chống race condition
        Inventory inv = inventoryRepository.findByVariantIdForUpdate(command.variantId())
                .orElseThrow(() -> new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, command.variantId()));

        BigDecimal currentOnHand = inv.getOnHandQty() != null ? inv.getOnHandQty() : BigDecimal.ZERO;
        BigDecimal newOnHand = currentOnHand.add(deltaQty);
        if (newOnHand.compareTo(BigDecimal.ZERO) < 0) {
            throw new AppException(InventoryErrorCode.NEGATIVE_ON_HAND_STOCK, currentOnHand, deltaQty);
        }

        // 2. Cập nhật tồn kho thực tế
        inv.setOnHandQty(newOnHand);

        // Nếu xuất kho từ đơn hàng đã đặt giữ trước đó -> giải phóng reservedQty
        if (command.releaseFromReserved() && deltaQty.compareTo(BigDecimal.ZERO) < 0) {
            BigDecimal dispatchedAbs = deltaQty.abs();
            BigDecimal currentReserved = inv.getReservedQty() != null ? inv.getReservedQty() : BigDecimal.ZERO;
            inv.setReservedQty(currentReserved.subtract(dispatchedAbs).max(BigDecimal.ZERO));
        }
        inventoryRepository.save(inv);

        UUID actorId = command.actorUserId() != null ? command.actorUserId() : iamApi.getCurrentUserId();

        // 3. Ghi thẻ kho bất biến (stock_movements)
        StockMovement movement = StockMovement.builder()
                .movementId(UUID.randomUUID())
                .inventoryId(inv.getInventoryId())
                .variantId(command.variantId())
                .movementType(command.movementType() != null ? MovementType.valueOf(command.movementType().name()) : MovementType.ADJUSTMENT_IN)
                .quantity(deltaQty)
                .balanceAfter(newOnHand)
                .referenceType(command.referenceType() != null ? command.referenceType() : "MANUAL_ADJUSTMENT")
                .referenceId(command.referenceId())
                .note(command.note())
                .createdBy(actorId)
                .build();
        stockMovementRepository.save(movement);

        // 4. Kiểm tra cảnh báo tồn tối thiểu
        if (inv.isLowStock()) {
            eventPublisher.publishEvent(new LowStockAlertEvent(
                    inv.getVariantId(), inv.getOnHandQty(), inv.getAvailableQty(), inv.getMinimumQty()
            ));
        }
    }

    @Override
    @Transactional
    public void initializeMainWarehouseInventory(UUID variantId) {
        if (variantId == null || inventoryRepository.findByVariantIdAndWarehouseCode(variantId, "WH_MAIN").isPresent()) return;
        Inventory inventory = Inventory.builder().variantId(variantId).warehouseCode("WH_MAIN")
                .onHandQty(BigDecimal.ZERO).reservedQty(BigDecimal.ZERO).minimumQty(BigDecimal.ZERO).build();
        inventoryRepository.save(inventory);
    }

    @Override
    @Transactional(readOnly = true)
    public VariantInventoryUsage getVariantDeletionUsage(UUID variantId) {
        return deletionUsage(variantId, inventoryRepository.findAllByVariantId(variantId));
    }

    @Override
    @Transactional
    public VariantInventoryUsage lockAndGetVariantDeletionUsage(UUID variantId) {
        return deletionUsage(variantId, inventoryRepository.findAllByVariantIdForUpdate(variantId));
    }

    private VariantInventoryUsage deletionUsage(UUID variantId, List<Inventory> inventories) {
        BigDecimal onHand = BigDecimal.ZERO;
        BigDecimal reserved = BigDecimal.ZERO;
        for (Inventory inventory : inventories) {
            onHand = onHand.add(inventory.getOnHandQty() == null ? BigDecimal.ZERO : inventory.getOnHandQty());
            reserved = reserved.add(inventory.getReservedQty() == null ? BigDecimal.ZERO : inventory.getReservedQty());
        }
        return new VariantInventoryUsage(variantId, onHand, reserved, stockMovementRepository.countByVariantId(variantId),
                stockCountItemRepository.countByVariantId(variantId));
    }

    @Override
    @Transactional
    public void deleteEmptyVariantInventory(UUID variantId) {
        List<Inventory> inventories = inventoryRepository.findAllByVariantIdForUpdate(variantId);
        boolean nonEmpty = inventories.stream().anyMatch(inventory ->
                (inventory.getOnHandQty() != null && inventory.getOnHandQty().signum() != 0)
                        || (inventory.getReservedQty() != null && inventory.getReservedQty().signum() != 0));
        if (nonEmpty || stockMovementRepository.countByVariantId(variantId) != 0 || stockCountItemRepository.countByVariantId(variantId) != 0) {
            throw new AppException(InventoryErrorCode.INVENTORY_NOT_EMPTY);
        }
        inventoryRepository.deleteByVariantId(variantId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasDraftGoodsReceipt(UUID purchaseOrderId) {
        if (purchaseOrderId == null) return false;
        return goodsReceiptRepository.existsByPurchaseOrderIdAndStatus(purchaseOrderId, "DRAFT");
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasConfirmedGoodsReceipt(UUID purchaseOrderId) {
        if (purchaseOrderId == null) return false;
        return goodsReceiptRepository.existsByPurchaseOrderIdAndStatus(purchaseOrderId, "CONFIRMED");
    }

    @Override
    @Transactional(readOnly = true)
    public List<GoodsReceiptSummaryDto> getReceiptsByPurchaseOrderId(UUID purchaseOrderId) {
        if (purchaseOrderId == null) return Collections.emptyList();
        return goodsReceiptRepository.findByPurchaseOrderId(purchaseOrderId).stream()
                .map(gr -> GoodsReceiptSummaryDto.builder()
                        .goodsReceiptId(gr.getGoodsReceiptId())
                        .receiptCode(gr.getReceiptCode())
                        .purchaseOrderId(gr.getPurchaseOrderId())
                        .status(gr.getStatus())
                        .receiptDate(gr.getReceiptDate())
                        .supplierInvoiceNo(gr.getSupplierInvoiceNo())
                        .totalAmount(gr.getTotalAmount())
                        .note(gr.getNote())
                        .createdBy(gr.getCreatedBy())
                        .confirmedBy(gr.getConfirmedBy())
                        .confirmedAt(gr.getConfirmedAt())
                        .build())
                .toList();
    }

    // =========================================================================
    // 2. NỘI BỘ MODULE INVENTORY (INVENTORY SERVICE) — UC-16.1 / UC-16.2
    // =========================================================================

    /**
     * UC-16.1 — Xem tồn kho chi tiết của một SKU.
     *
     * @param variantId mã biến thể
     * @return tồn thực tế, đang giữ, khả dụng và ngưỡng
     * @throws AppException INV_001 nếu SKU chưa có dòng tồn kho
     */
    @Override
    @Transactional(readOnly = true)
    public StockSummaryDto getInventoryByVariantId(UUID variantId) {
        return getStockSummary(variantId)
                .orElseThrow(() -> new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, variantId));
    }

    /**
     * UC-16.1 — Lịch sử thẻ kho dạng thô của một SKU, mới nhất trước.
     *
     * @param variantId mã biến thể
     * @param pageable  trang và kích thước do client gửi
     * @return trang các biến động tồn kho
     */
    @Override
    @Transactional(readOnly = true)
    public Page<StockMovement> getMovementsByVariantId(UUID variantId, Pageable pageable) {
        // Chỉ cho sort theo các cột trong whitelist để chặn sort theo cột tùy ý.
        Pageable safePageable = com.aquasuite.ims.util.PageableUtils.sanitizePageable(
                pageable, Set.of("createdAt", "movementType", "quantity", "balanceAfter"));
        return stockMovementRepository.findByVariantIdOrderByCreatedAtDesc(variantId, safePageable);
    }

    /**
     * Điều chỉnh tồn thủ công (ngoài phạm vi UC-16.1/16.2): đổi dấu số lượng thành loại phiếu rồi
     * dùng chung luồng {@link #adjustPhysicalStock(StockAdjustCommand)}.
     *
     * @param variantId   mã biến thể
     * @param deltaQty    số lượng chênh lệch, khác 0
     * @param reason      lý do điều chỉnh, lưu vào ghi chú thẻ kho
     * @param actorUserId người thực hiện
     * @throws AppException nếu số lượng bằng 0 hoặc làm tồn thực tế âm
     */
    @Override
    @Transactional
    public void manualAdjustStock(UUID variantId, BigDecimal deltaQty, String reason, UUID actorUserId) {
        // Bước 1: số lượng điều chỉnh phải khác 0.
        if (deltaQty == null || deltaQty.compareTo(BigDecimal.ZERO) == 0) {
            throw new AppException(InventoryErrorCode.INVALID_ADJUST_QUANTITY);
        }
        // Bước 2: số dương là điều chỉnh tăng, số âm là điều chỉnh giảm.
        MovementType type = deltaQty.compareTo(BigDecimal.ZERO) > 0
                ? MovementType.ADJUSTMENT_IN
                : MovementType.ADJUSTMENT_OUT;

        StockAdjustCommand command = StockAdjustCommand.builder()
                .variantId(variantId)
                .movementType(com.aquasuite.ims.enums.inventory.StockMovementType.valueOf(type.name()))
                .deltaQty(deltaQty)
                .releaseFromReserved(false)
                .referenceType("MANUAL_ADJUSTMENT")
                .referenceId(null)
                .note(reason)
                .actorUserId(actorUserId)
                .build();

        // Bước 3: cộng/trừ tồn, ghi thẻ kho và kiểm tra cảnh báo tồn thấp.
        adjustPhysicalStock(command);
    }

    /**
     * UC-16.1 — Tra cứu danh sách tồn kho có lọc và phân trang.
     *
     * Luồng: chuẩn hóa tham số → (nếu có từ khóa) tìm tập SKU khớp từ Catalog → lọc và phân trang
     * trên bảng {@code inventories} → gắn thông tin SKU và tính trạng thái cho từng dòng.
     *
     * @param keyword      từ khóa theo mã SKU, tên sản phẩm hoặc tên biến thể
     * @param status       IN_STOCK | LOW_STOCK | OUT_OF_STOCK; giá trị lạ được bỏ qua
     * @param lowStockOnly true để chỉ lấy SKU có min > 0 và khả dụng ≤ min
     * @param pageable     trang, kích thước và sắp xếp
     * @return trang các dòng tồn kho đã gắn thông tin SKU
     */
    @Override
    @Transactional(readOnly = true)
    public Page<InventoryListItemResponse> searchInventory(String keyword, String status, boolean lowStockOnly, Pageable pageable) {
        // Bước 1: chuẩn hóa trạng thái lọc (giá trị lạ → null = không lọc).
        String normalizedStatus = normalizeStatus(status);
        // Bước 2: chỉ cho sort theo các cột trong whitelist.
        Pageable safePageable = com.aquasuite.ims.util.PageableUtils.sanitizePageable(
                pageable, Set.of("updatedAt", "onHandQty", "reservedQty", "minimumQty", "maximumQty", "warehouseCode"));

        // Bước 3 (có từ khóa): tên/mã SKU nằm ở Catalog nên phải lấy tập variantId khớp từ Catalog trước,
        // rồi lọc trên inventories để phân trang vẫn chính xác ở tầng CSDL.
        if (StringUtils.hasText(keyword)) {
            Set<UUID> matchedVariantIds = resolveVariantIdsByKeyword(keyword.trim());
            if (matchedVariantIds.isEmpty()) {
                // Không SKU nào khớp từ khóa → trả trang rỗng, FE hiển thị "Không tìm thấy SKU phù hợp."
                return Page.empty(safePageable);
            }
            Page<Inventory> page = inventoryRepository.searchByVariantIds(matchedVariantIds, lowStockOnly, normalizedStatus, safePageable);
            // Bước 4: gắn mã/tên/đơn vị SKU và tính khả dụng, trạng thái.
            return enrich(page);
        }

        // Bước 3 (không có từ khóa): lọc trực tiếp trên toàn bộ inventories.
        Page<Inventory> page = inventoryRepository.search(lowStockOnly, normalizedStatus, safePageable);
        // Bước 4: gắn mã/tên/đơn vị SKU và tính khả dụng, trạng thái.
        return enrich(page);
    }

    /**
     * UC-16.1 — Danh sách SKU tồn thấp trên toàn kho, dùng lại đúng điều kiện {@code lowStockOnly}.
     *
     * @param pageable trang, kích thước và sắp xếp
     * @return trang các SKU tồn thấp đã gắn thông tin SKU
     */
    @Override
    @Transactional(readOnly = true)
    public Page<InventoryListItemResponse> getLowStockItems(Pageable pageable) {
        Pageable safePageable = com.aquasuite.ims.util.PageableUtils.sanitizePageable(
                pageable, Set.of("updatedAt", "onHandQty", "reservedQty", "minimumQty", "maximumQty", "warehouseCode"));
        // Danh sách tồn thấp toàn kho: tái dùng đúng định nghĩa low-stock trong câu truy vấn search.
        return enrich(inventoryRepository.search(true, null, safePageable));
    }

    /**
     * UC-16.2 — Cấu hình ngưỡng tồn an toàn của một SKU.
     *
     * Chỉ đổi {@code minimum_qty} và {@code maximum_qty}; tồn thực tế và số đang giữ giữ nguyên.
     * Nhật ký thay đổi và cảnh báo tồn thấp được xử lý bằng sự kiện sau khi commit, nên nếu các việc đó
     * lỗi thì ngưỡng mới vẫn được giữ.
     *
     * @param variantId   mã biến thể
     * @param minimumQty  ngưỡng tối thiểu, bắt buộc và ≥ 0 (bằng 0 là tắt theo dõi sắp hết)
     * @param maximumQty  ngưỡng tối đa, null là không giới hạn; nếu có phải ≥ minimumQty
     * @param actorUserId người thực hiện; null thì lấy người đang đăng nhập
     * @return tồn kho của SKU sau khi đổi ngưỡng
     * @throws AppException INV_018 nếu ngưỡng không hợp lệ, INV_001 nếu SKU chưa có dòng tồn kho
     */
    @Override
    @Transactional
    public StockSummaryDto updateThreshold(UUID variantId, BigDecimal minimumQty, BigDecimal maximumQty, UUID actorUserId) {
        // Bước 1: kiểm tra min ≥ 0 và max ≥ min (GBR-TH-01); sai thì báo INV_018.
        validateThreshold(minimumQty, maximumQty);

        // Bước 2: khóa dòng tồn (SELECT ... FOR UPDATE) để hai người cùng sửa không ghi đè nhau;
        // không có dòng tồn thì báo INV_001.
        Inventory inv = inventoryRepository.findByVariantIdForUpdate(variantId)
                .orElseThrow(() -> new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, variantId));

        // Bước 3: giữ lại ngưỡng cũ để ghi nhật ký "cũ → mới".
        BigDecimal oldMin = inv.getMinimumQty();
        BigDecimal oldMax = inv.getMaximumQty();

        // Bước 4: lưu ngưỡng mới; không đụng tồn thực tế và số đang giữ.
        inv.setMinimumQty(minimumQty);
        inv.setMaximumQty(maximumQty);
        inventoryRepository.save(inv);

        // Bước 5: phát sự kiện để InventoryThresholdAuditListener ghi audit_logs sau khi commit.
        UUID actorId = actorUserId != null ? actorUserId : iamApi.getCurrentUserId();
        eventPublisher.publishEvent(new InventoryThresholdChangedEvent(
                actorId, variantId, oldMin, oldMax, minimumQty, maximumQty));

        // Bước 6: ngưỡng mới có thể khiến SKU rơi vào mức sắp hết ngay → phát cảnh báo (GBR-TH-02).
        if (inv.isLowStock()) {
            eventPublisher.publishEvent(new LowStockAlertEvent(
                    inv.getVariantId(), inv.getOnHandQty(), inv.getAvailableQty(), inv.getMinimumQty()));
        }
        // Bước 7: trả tồn kho sau khi đổi ngưỡng để FE cập nhật.
        return toDto(inv);
    }

    /**
     * Kiểm tra ngưỡng tồn (GBR-TH-01): tối thiểu bắt buộc và ≥ 0; tối đa (nếu có) ≥ tối thiểu.
     * Quy tắc "max ≥ min" phụ thuộc hai trường nên không đặt bằng annotation trên DTO được.
     *
     * @param minimumQty ngưỡng tối thiểu
     * @param maximumQty ngưỡng tối đa, có thể null
     * @throws AppException INV_018 nếu vi phạm
     */
    private void validateThreshold(BigDecimal minimumQty, BigDecimal maximumQty) {
        // Min bắt buộc và không âm.
        if (minimumQty == null || minimumQty.compareTo(BigDecimal.ZERO) < 0) {
            throw new AppException(InventoryErrorCode.INVALID_THRESHOLD);
        }
        // Max để trống là không giới hạn; nếu có thì không được nhỏ hơn min.
        if (maximumQty != null && maximumQty.compareTo(minimumQty) < 0) {
            throw new AppException(InventoryErrorCode.INVALID_THRESHOLD);
        }
    }

    /**
     * Chuẩn hóa tham số trạng thái lọc; giá trị rỗng hoặc không hợp lệ được coi như không lọc.
     *
     * @param status chuỗi trạng thái client gửi
     * @return tên enum chữ hoa (IN_STOCK | LOW_STOCK | OUT_OF_STOCK) hoặc null
     */
    private String normalizeStatus(String status) {
        if (!StringUtils.hasText(status)) return null;
        try {
            return InventoryStockStatus.valueOf(status.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Tìm tập variantId có mã SKU, tên sản phẩm hoặc tên biến thể chứa từ khóa (không phân biệt hoa thường).
     * Chỉ xét các SKU đang hoạt động trong Catalog.
     *
     * @param keyword từ khóa đã trim
     * @return tập variantId khớp; rỗng nếu không có SKU nào khớp
     */
    private Set<UUID> resolveVariantIdsByKeyword(String keyword) {
        String needle = keyword.toLowerCase(Locale.ROOT);
        // Lấy danh sách SKU đang hoạt động từ Catalog rồi so khớp từ khóa trong bộ nhớ.
        return catalogApi.getAllActiveSkus().stream()
                .filter(sku -> contains(sku.sku(), needle)
                        || contains(sku.productName(), needle)
                        || contains(sku.variantName(), needle))
                .map(CatalogSkuSummaryDto::variantId)
                .collect(Collectors.toSet());
    }

    /**
     * So khớp chuỗi chứa từ khóa, bỏ qua giá trị null.
     *
     * @param value       chuỗi cần kiểm tra
     * @param lowerNeedle từ khóa đã đổi sang chữ thường
     * @return true nếu value chứa từ khóa
     */
    private boolean contains(String value, String lowerNeedle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerNeedle);
    }

    /**
     * Gắn thông tin SKU (mã, tên, đơn vị) từ Catalog vào trang tồn kho để trả về cho màn tra cứu.
     * Gọi Catalog một lần cho cả trang thay vì từng dòng (tránh N+1).
     *
     * @param page trang dòng tồn kho lấy từ CSDL
     * @return trang DTO đã có thông tin SKU, khả dụng và trạng thái
     */
    private Page<InventoryListItemResponse> enrich(Page<Inventory> page) {
        // Gom variantId của cả trang để tra Catalog một lần.
        List<UUID> variantIds = page.getContent().stream().map(Inventory::getVariantId).toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = variantIds.isEmpty()
                ? Collections.emptyMap()
                : catalogApi.getSkuSummaries(variantIds);
        // Ghép từng dòng tồn với thông tin SKU tương ứng.
        return page.map(inv -> toListItem(inv, skuMap.get(inv.getVariantId())));
    }

    /**
     * Chuyển một dòng tồn kho thành DTO hiển thị trên bảng tra cứu.
     *
     * @param inv dòng tồn kho
     * @param sku thông tin SKU từ Catalog; có thể null nếu SKU không còn hoạt động
     * @return DTO gồm tồn, đang giữ, khả dụng, ngưỡng và trạng thái
     */
    private InventoryListItemResponse toListItem(Inventory inv, CatalogSkuSummaryDto sku) {
        // Ưu tiên tên sản phẩm; không có thì dùng tên biến thể.
        String productName = sku == null ? null
                : (sku.productName() != null ? sku.productName() : sku.variantName());
        return InventoryListItemResponse.builder()
                .variantId(inv.getVariantId())
                .sku(sku != null ? sku.sku() : null)
                .productName(productName)
                .unit(sku != null ? sku.unit() : null)
                .onHandQty(inv.getOnHandQty())
                .reservedQty(inv.getReservedQty())
                .availableQty(inv.getAvailableQty())
                .minimumQty(inv.getMinimumQty())
                .maximumQty(inv.getMaximumQty())
                .status(computeStatus(inv))
                .lowStock(inv.isLowStock())
                .build();
    }

    /**
     * Suy ra trạng thái tồn kho hiển thị (GBR-IV-02). Thứ tự kiểm tra quan trọng: Hết hàng được xét trước Sắp hết.
     *
     * @param inv dòng tồn kho
     * @return OUT_OF_STOCK, LOW_STOCK hoặc IN_STOCK
     */
    private InventoryStockStatus computeStatus(Inventory inv) {
        // Khả dụng ≤ 0 → Hết hàng, bất kể ngưỡng.
        if (inv.getAvailableQty().compareTo(BigDecimal.ZERO) <= 0) {
            return InventoryStockStatus.OUT_OF_STOCK;
        }
        // Có cài min > 0 và khả dụng ≤ min → Sắp hết.
        if (inv.isLowStock()) {
            return InventoryStockStatus.LOW_STOCK;
        }
        // Còn lại (kể cả min = 0, tức không theo dõi) → Còn hàng.
        return InventoryStockStatus.IN_STOCK;
    }

    /**
     * Chuyển dòng tồn kho thành DTO tóm tắt dùng cho chi tiết SKU và cho các module khác.
     *
     * @param inv dòng tồn kho
     * @return DTO tồn kho
     */
    private StockSummaryDto toDto(Inventory inv) {
        return StockSummaryDto.builder()
                .inventoryId(inv.getInventoryId())
                .variantId(inv.getVariantId())
                .warehouseCode(inv.getWarehouseCode())
                .onHandQty(inv.getOnHandQty())
                .reservedQty(inv.getReservedQty())
                .availableQty(inv.getAvailableQty())
                .minimumQty(inv.getMinimumQty())
                .maximumQty(inv.getMaximumQty())
                .isLowStock(inv.isLowStock())
                .build();
    }
}
