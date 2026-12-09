package com.aquasuite.ims.service.inventory.impl;

import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.inventory.response.InventoryInboundKpiResponse;
import com.aquasuite.ims.dto.inventory.response.ReadableStockMovementResponse;
import com.aquasuite.ims.dto.inventory.response.VariantInboundDetailResponse;
import com.aquasuite.ims.dto.inventory.response.VariantInboundDetailResponse.PurchaseOrderTrackingItem;
import com.aquasuite.ims.dto.inventory.response.VariantInboundDetailResponse.VariantGoodsReceiptBrief;
import com.aquasuite.ims.dto.inventory.response.VariantInboundSummaryResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderBriefView;
import com.aquasuite.ims.dto.purchasing.response.VariantPurchaseOrderLineView;
import com.aquasuite.ims.entity.inventory.GoodsReceipt;
import com.aquasuite.ims.entity.inventory.GoodsReceiptItem;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.entity.inventory.StockMovement;
import com.aquasuite.ims.enums.inventory.MovementType;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.inventory.InventoryErrorCode;
import com.aquasuite.ims.repository.inventory.GoodsReceiptItemRepository;
import com.aquasuite.ims.repository.inventory.GoodsReceiptRepository;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.StockMovementRepository;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryInboundTrackingService;
import com.aquasuite.ims.service.purchasing.PurchaseOrderTrackingQueryService;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.util.PageableUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Triển khai theo dõi hàng đang về cho màn Quản lý Tồn kho (bổ trợ UC-17.1, cầu nối sang nhập kho UC-16.1).
 *
 * Toàn bộ method chỉ đọc. Dữ liệu được ghép từ:
 *   - Tồn kho ({@code inventories}) và thẻ kho ({@code stock_movements}) của module Inventory.
 *   - Dòng đơn mua còn mở qua {@link PurchaseOrderTrackingQueryService} (module Purchasing, không JOIN chéo domain).
 *   - Phiếu nhập kho ({@code goods_receipts}, {@code goods_receipt_items}).
 *   - Mã đơn bán (Sales) và tên người thao tác (IAM) để hiển thị cho dễ đọc.
 *
 * Khái niệm dùng chung:
 *   - Hàng đang về = tổng số lượng còn chưa nhận của các dòng PO ở trạng thái CONFIRMED / PARTIALLY_RECEIVED.
 *   - Dự kiến = khả dụng + hàng đang về.
 *   - Gợi ý hành động ({@link #computeRestockHint}): NONE, NEED_ORDER, INCOMING_PARTIAL, INCOMING_COVERED.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryInboundTrackingServiceImpl implements InventoryInboundTrackingService {

    /** Số SKU tối đa mỗi lần gọi {@link #getInboundSummaries}, tránh FE gửi cả kho trong một request. */
    private static final int MAX_SUMMARY_BATCH_SIZE = 100;
    /** Mã kho chính; hệ thống hiện chỉ có một kho. */
    private static final String MAIN_WAREHOUSE = "WH_MAIN";

    /** Đọc dòng tồn kho. */
    private final InventoryRepository inventoryRepository;
    /** Đọc phiếu nhập kho theo đơn mua hoặc theo mã phiếu. */
    private final GoodsReceiptRepository goodsReceiptRepository;
    /** Đọc số lượng của SKU trong từng phiếu nhập. */
    private final GoodsReceiptItemRepository goodsReceiptItemRepository;
    /** Đọc thẻ kho. */
    private final StockMovementRepository stockMovementRepository;
    /** Hợp đồng truy vấn dòng PO và tóm tắt PO của module Purchasing. */
    private final PurchaseOrderTrackingQueryService poTrackingQueryService;
    /** Lấy mã đơn bán để hiển thị trên dòng xuất kho. */
    private final SalesQueryService salesQueryService;
    /** Lấy họ tên người thao tác. */
    private final IamQueryService iamApi;
    /** Đọc ghi chú dạng JSON của dòng xuất kho. */
    private final ObjectMapper objectMapper;

    /**
     * Tính số liệu 4 thẻ KPI đầu trang trên toàn kho chính.
     *
     * @return tổng SKU, số SKU cần đặt (NEED_ORDER hoặc INCOMING_PARTIAL), số SKU/lượng đang về,
     *         số PO mở và trễ hẹn, số SKU/lượng đang giữ
     */
    @Override
    @Transactional(readOnly = true)
    public InventoryInboundKpiResponse getKpiOverview() {
        // Bước 1: lấy mọi dòng tồn của kho chính.
        List<Inventory> allInventories = inventoryRepository.findAll().stream()
                .filter(inv -> MAIN_WAREHOUSE.equals(inv.getWarehouseCode()))
                .toList();

        // Bước 2: lấy mọi dòng PO còn mở từ module Purchasing.
        List<VariantPurchaseOrderLineView> openLines = poTrackingQueryService.findAllOpenLines();
        LocalDate today = LocalDate.now();

        Map<UUID, BigDecimal> incomingByVariant = new HashMap<>();
        Set<UUID> openPoIds = new HashSet<>();
        Set<UUID> overduePoIds = new HashSet<>();

        // Bước 3: cộng dồn hàng đang về theo SKU; đếm PO mở và PO quá ngày hẹn giao.
        for (VariantPurchaseOrderLineView line : openLines) {
            BigDecimal rem = safeQty(line.remainingQty());
            if (rem.compareTo(BigDecimal.ZERO) > 0) {
                incomingByVariant.merge(line.variantId(), rem, BigDecimal::add);
                openPoIds.add(line.purchaseOrderId());
                if (line.expectedDate() != null && line.expectedDate().isBefore(today)) {
                    overduePoIds.add(line.purchaseOrderId());
                }
            }
        }

        long needOrderCount = 0;
        long reservedSkuCount = 0;
        BigDecimal totalReservedQty = BigDecimal.ZERO;

        // Bước 4: duyệt từng SKU để đếm SKU đang giữ hàng và SKU cần đặt thêm.
        for (Inventory inv : allInventories) {
            BigDecimal reserved = safeQty(inv.getReservedQty());
            if (reserved.compareTo(BigDecimal.ZERO) > 0) {
                reservedSkuCount++;
                totalReservedQty = totalReservedQty.add(reserved);
            }
            // "Cần đặt" gồm SKU chưa có PO (NEED_ORDER) và SKU có PO nhưng vẫn thiếu (INCOMING_PARTIAL).
            BigDecimal incoming = incomingByVariant.getOrDefault(inv.getVariantId(), BigDecimal.ZERO);
            String hint = computeRestockHint(inv, incoming);
            if ("NEED_ORDER".equals(hint) || "INCOMING_PARTIAL".equals(hint)) {
                needOrderCount++;
            }
        }

        // Bước 5: tổng lượng hàng đang về của toàn kho.
        BigDecimal totalIncomingQty = incomingByVariant.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Bước 6: đóng gói kết quả cho 4 thẻ KPI.
        return InventoryInboundKpiResponse.builder()
                .totalSkus(allInventories.size())
                .needOrderCount(needOrderCount)
                .incomingSkuCount(incomingByVariant.size())
                .totalIncomingQty(totalIncomingQty)
                .openPoCount(openPoIds.size())
                .overduePoCount(overduePoIds.size())
                .reservedSkuCount(reservedSkuCount)
                .totalReservedQty(totalReservedQty)
                .build();
    }

    /**
     * Tóm tắt hàng đang về và gợi ý hành động cho các SKU đang hiển thị trên bảng tồn kho
     * (cột "Đang về (PO)", nhãn dưới cột Trạng thái, nút "Đặt mua"/"Theo dõi PO").
     *
     * @param variantIds các SKU của trang hiện tại, tối đa {@value #MAX_SUMMARY_BATCH_SIZE}
     * @return map variantId → lượng đang về, số PO mở, ngày hẹn gần nhất, có trễ hẹn, gợi ý, số lượng còn thiếu
     * @throws AppException INVALID_REQUEST_PARAM nếu gửi quá số SKU cho phép
     */
    @Override
    @Transactional(readOnly = true)
    public Map<UUID, VariantInboundSummaryResponse> getInboundSummaries(Collection<UUID> variantIds) {
        // Bước 1: bỏ null và trùng; danh sách rỗng thì trả map rỗng.
        if (variantIds == null || variantIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<UUID> uniqueIds = variantIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (uniqueIds.isEmpty()) {
            return Collections.emptyMap();
        }
        // Bước 2: giới hạn số SKU mỗi lần gọi.
        if (uniqueIds.size() > MAX_SUMMARY_BATCH_SIZE) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Số lượng variantIds truy vấn mỗi lần không vượt quá " + MAX_SUMMARY_BATCH_SIZE);
        }

        // Bước 3: lấy tồn kho chính của các SKU này (một truy vấn).
        Map<UUID, Inventory> invByVariant = inventoryRepository
                .findByVariantIdInAndWarehouseCode(uniqueIds, MAIN_WAREHOUSE).stream()
                .collect(Collectors.toMap(Inventory::getVariantId, Function.identity(), (a, b) -> a));

        // Bước 4: lấy các dòng PO còn mở của các SKU này rồi nhóm theo SKU.
        List<VariantPurchaseOrderLineView> openLines = poTrackingQueryService.findLinesByVariantIds(uniqueIds, false);
        Map<UUID, List<VariantPurchaseOrderLineView>> linesByVariant = openLines.stream()
                .collect(Collectors.groupingBy(VariantPurchaseOrderLineView::variantId));

        LocalDate today = LocalDate.now();
        Map<UUID, VariantInboundSummaryResponse> result = new LinkedHashMap<>();

        // Bước 5: tính tóm tắt cho từng SKU.
        for (UUID variantId : uniqueIds) {
            List<VariantPurchaseOrderLineView> lines = linesByVariant.getOrDefault(variantId, Collections.emptyList());
            BigDecimal incomingQty = BigDecimal.ZERO;
            Set<UUID> poIds = new HashSet<>();
            LocalDate nearestExpected = null;
            boolean hasOverdue = false;

            // 5a: cộng phần còn chưa nhận; tìm ngày hẹn gần nhất và đánh dấu nếu có PO quá hẹn.
            for (VariantPurchaseOrderLineView line : lines) {
                BigDecimal rem = safeQty(line.remainingQty());
                if (rem.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                incomingQty = incomingQty.add(rem);
                poIds.add(line.purchaseOrderId());
                LocalDate exp = line.expectedDate();
                if (exp != null) {
                    if (exp.isBefore(today)) {
                        hasOverdue = true;
                    }
                    if (nearestExpected == null || exp.isBefore(nearestExpected)) {
                        nearestExpected = exp;
                    }
                }
            }

            // 5b: xếp loại gợi ý hành động và tính số lượng còn thiếu.
            Inventory inv = invByVariant.get(variantId);
            String hint = computeRestockHint(inv, incomingQty);
            BigDecimal suggestedQty = computeSuggestedOrderQty(inv, incomingQty, hint);

            // 5c: đóng gói kết quả của SKU.
            result.put(variantId, VariantInboundSummaryResponse.builder()
                    .variantId(variantId)
                    .incomingQty(incomingQty)
                    .openPoCount(poIds.size())
                    .nearestExpectedDate(nearestExpected)
                    .hasOverduePo(hasOverdue)
                    .suggestedOrderQty(suggestedQty)
                    .restockActionHint(hint)
                    .build());
        }

        return result;
    }

    /**
     * Tiến độ các đơn mua (PO) và phiếu nhập kho (GRN) của một SKU — tab "Đơn mua" trong hộp Chi tiết.
     *
     * @param variantId        mã biến thể
     * @param includeCompleted true để lấy cả PO đã nhận đủ; false chỉ lấy PO còn mở
     * @return tồn hiện tại, hàng đang về, dự kiến, và từng PO kèm số đặt/đã nhận/còn thiếu, % tiến độ, các đợt nhập
     * @throws AppException INV_001 nếu SKU chưa có dòng tồn kho
     */
    @Override
    @Transactional(readOnly = true)
    public VariantInboundDetailResponse getVariantPurchaseOrders(UUID variantId, boolean includeCompleted) {
        // Bước 1: SKU phải có dòng tồn kho.
        Inventory inv = inventoryRepository.findByVariantId(variantId)
                .orElseThrow(() -> new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, variantId));

        // Bước 2: lấy các dòng PO của SKU (chỉ PO mở, hoặc cả PO đã xong nếu được yêu cầu).
        List<VariantPurchaseOrderLineView> lines = poTrackingQueryService
                .findLinesByVariantIds(List.of(variantId), includeCompleted);

        // Bước 3: lấy các phiếu nhập kho của những PO đó.
        Set<UUID> poIds = lines.stream().map(VariantPurchaseOrderLineView::purchaseOrderId).collect(Collectors.toSet());
        List<GoodsReceipt> receipts = poIds.isEmpty()
                ? Collections.emptyList()
                : goodsReceiptRepository.findByPurchaseOrderIdInOrderByCreatedAtDesc(poIds);

        // Bước 4: số lượng của đúng SKU này trong từng phiếu nhập (một phiếu có thể gồm nhiều SKU).
        Set<UUID> receiptIds = receipts.stream().map(GoodsReceipt::getGoodsReceiptId).collect(Collectors.toSet());
        Map<UUID, BigDecimal> variantQtyByReceiptId = receiptIds.isEmpty()
                ? Collections.emptyMap()
                : goodsReceiptItemRepository.findByGoodsReceiptIdInAndVariantId(receiptIds, variantId).stream()
                        .collect(Collectors.toMap(
                                GoodsReceiptItem::getGoodsReceiptId,
                                item -> safeQty(item.getQuantity()),
                                BigDecimal::add));

        // Bước 5: lấy tên người nhập/xác nhận phiếu để hiển thị.
        Set<UUID> actorIds = receipts.stream()
                .map(gr -> gr.getConfirmedBy() != null ? gr.getConfirmedBy() : gr.getCreatedBy())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> userNames = resolveUserNames(actorIds);

        Map<UUID, List<GoodsReceipt>> receiptsByPoId = receipts.stream()
                .collect(Collectors.groupingBy(GoodsReceipt::getPurchaseOrderId));

        LocalDate today = LocalDate.now();
        BigDecimal totalIncoming = BigDecimal.ZERO;
        int openPoCount = 0;
        boolean hasOverdue = false;
        List<PurchaseOrderTrackingItem> poItems = new ArrayList<>(lines.size());

        // Bước 6: dựng thông tin theo dõi cho từng dòng PO.
        for (VariantPurchaseOrderLineView line : lines) {
            BigDecimal ordered = safeQty(line.orderedQty());
            BigDecimal received = safeQty(line.receivedQty());
            BigDecimal remaining = safeQty(line.remainingQty());
            // 6a: PO còn mở khi đã xác nhận hoặc mới nhận một phần; trễ hẹn khi còn thiếu và đã qua ngày hẹn.
            boolean isOpen = "CONFIRMED".equals(line.status()) || "PARTIALLY_RECEIVED".equals(line.status());
            boolean overdue = isOpen && remaining.compareTo(BigDecimal.ZERO) > 0
                    && line.expectedDate() != null && line.expectedDate().isBefore(today);

            // 6b: chỉ PO còn mở và còn thiếu mới được tính vào hàng đang về.
            if (isOpen && remaining.compareTo(BigDecimal.ZERO) > 0) {
                totalIncoming = totalIncoming.add(remaining);
                openPoCount++;
                if (overdue) {
                    hasOverdue = true;
                }
            }

            // 6c: % tiến độ = đã nhận / đã đặt, làm tròn và tối đa 100.
            int progressPercent = ordered.compareTo(BigDecimal.ZERO) > 0
                    ? received.multiply(BigDecimal.valueOf(100))
                            .divide(ordered, 0, RoundingMode.HALF_UP)
                            .min(BigDecimal.valueOf(100))
                            .intValue()
                    : 0;

            // 6d: các đợt phiếu nhập của PO này có chứa SKU đang xem.
            List<VariantGoodsReceiptBrief> variantReceipts = receiptsByPoId
                    .getOrDefault(line.purchaseOrderId(), Collections.emptyList()).stream()
                    .filter(gr -> variantQtyByReceiptId.containsKey(gr.getGoodsReceiptId()))
                    .map(gr -> {
                        UUID actor = gr.getConfirmedBy() != null ? gr.getConfirmedBy() : gr.getCreatedBy();
                        return VariantGoodsReceiptBrief.builder()
                                .goodsReceiptId(gr.getGoodsReceiptId())
                                .receiptCode(gr.getReceiptCode())
                                .receiptDate(gr.getReceiptDate())
                                .confirmedAt(gr.getConfirmedAt())
                                .receivedQty(variantQtyByReceiptId.get(gr.getGoodsReceiptId()))
                                .confirmedByName(userNames.get(actor))
                                .build();
                    })
                    .toList();

            poItems.add(PurchaseOrderTrackingItem.builder()
                    .purchaseOrderId(line.purchaseOrderId())
                    .purchaseOrderItemId(line.purchaseOrderItemId())
                    .poCode(line.poCode())
                    .status(line.status())
                    .statusLabel(line.statusLabel())
                    .supplierId(line.supplierId())
                    .supplierCode(line.supplierCode())
                    .supplierName(line.supplierName())
                    .orderDate(line.orderDate())
                    .expectedDate(line.expectedDate())
                    .overdue(overdue)
                    .unit(line.unit())
                    .orderedQty(ordered)
                    .receivedQty(received)
                    .remainingQty(remaining)
                    .unitCost(line.unitCost())
                    .progressPercent(progressPercent)
                    .receipts(variantReceipts)
                    .build());
        }

        // Bước 7: trả tồn hiện tại kèm dự kiến = khả dụng + hàng đang về.
        BigDecimal available = inv.getAvailableQty();
        return VariantInboundDetailResponse.builder()
                .variantId(variantId)
                .onHandQty(safeQty(inv.getOnHandQty()))
                .reservedQty(safeQty(inv.getReservedQty()))
                .availableQty(available)
                .minimumQty(safeQty(inv.getMinimumQty()))
                .maximumQty(inv.getMaximumQty())
                .incomingQty(totalIncoming)
                .projectedAvailableQty(available.add(totalIncoming))
                .openPoCount(openPoCount)
                .hasOverduePo(hasOverdue)
                .purchaseOrders(poItems)
                .build();
    }

    /**
     * Lịch sử thẻ kho dễ đọc của một SKU — tab "Lịch sử thẻ kho" trong hộp Chi tiết (UC-17.1 bước 6).
     *
     * So với API thô, mỗi dòng được: đổi loại biến động sang tiếng Việt, gắn mã chứng từ
     * (mã phiếu nhập/PO/nhà cung cấp, mã đơn bán), bỏ ghi chú JSON kỹ thuật và gắn tên người thao tác.
     * Các tra cứu phụ được gom theo lô cho cả trang để tránh N+1.
     *
     * @param variantId mã biến thể
     * @param group     ALL | INBOUND | OUTBOUND | ADJUSTMENT
     * @param pageable  trang và kích thước
     * @return trang các biến động dạng dễ đọc
     * @throws AppException INV_001 nếu SKU chưa có dòng tồn kho; INVALID_REQUEST_PARAM nếu nhóm không hợp lệ
     */
    @Override
    @Transactional(readOnly = true)
    public Page<ReadableStockMovementResponse> getReadableMovements(UUID variantId, String group, Pageable pageable) {
        // Bước 1: SKU phải có dòng tồn kho.
        if (inventoryRepository.findByVariantId(variantId).isEmpty()) {
            throw new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, variantId);
        }

        // Bước 2: chỉ cho sort theo các cột trong whitelist.
        Pageable safePageable = PageableUtils.sanitizePageable(
                pageable, Set.of("createdAt", "movementType", "quantity", "balanceAfter"));

        // Bước 3: đổi nhóm (Nhập/Xuất/Điều chỉnh) thành danh sách loại biến động rồi truy vấn thẻ kho.
        List<MovementType> filterTypes = resolveMovementGroup(group);
        Page<StockMovement> page = filterTypes == null
                ? stockMovementRepository.findByVariantIdOrderByCreatedAtDesc(variantId, safePageable)
                : stockMovementRepository.findByVariantIdAndMovementTypeInOrderByCreatedAtDesc(
                        variantId, filterTypes, safePageable);

        // Chưa có biến động → FE hiển thị "Chưa có biến động tồn kho nào."
        if (page.isEmpty()) {
            return Page.empty(safePageable);
        }

        List<StockMovement> movements = page.getContent();

        // Bước 4: tra cứu theo lô thông tin chứng từ cho cả trang.
        // 4.1. Batch tra cứu GoodsReceipt + PurchaseOrder cho các dòng GOODS_RECEIPT
        Set<String> receiptCodes = movements.stream()
                .filter(m -> m.getMovementType() == MovementType.GOODS_RECEIPT && StringUtils.hasText(m.getReferenceId()))
                .map(StockMovement::getReferenceId)
                .collect(Collectors.toSet());

        Map<String, GoodsReceipt> grByCode = receiptCodes.isEmpty()
                ? Collections.emptyMap()
                : goodsReceiptRepository.findByReceiptCodeIn(receiptCodes).stream()
                        .collect(Collectors.toMap(GoodsReceipt::getReceiptCode, Function.identity(), (a, b) -> a));

        Set<UUID> poIds = grByCode.values().stream()
                .map(GoodsReceipt::getPurchaseOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, PurchaseOrderBriefView> poBriefById = poIds.isEmpty()
                ? Collections.emptyMap()
                : poTrackingQueryService.findOrderBriefsByIds(poIds);

        // 4.2. Giải mã an toàn thông tin đơn bán / phiếu xuất cho các dòng STOCK_DISPATCH
        Map<UUID, ParsedDispatchPayload> dispatchByMovementId = new HashMap<>();
        Set<UUID> orderIds = new HashSet<>();
        for (StockMovement m : movements) {
            if (m.getMovementType() == MovementType.STOCK_DISPATCH) {
                ParsedDispatchPayload parsed = parseDispatchPayload(m);
                dispatchByMovementId.put(m.getMovementId(), parsed);
                if (parsed.orderId() != null) {
                    orderIds.add(parsed.orderId());
                }
            }
        }
        Map<UUID, String> orderCodeById = orderIds.isEmpty()
                ? Collections.emptyMap()
                : safeGetOrderCodes(orderIds);

        // 4.3. Batch tra cứu tên người thực hiện từ IAM
        Set<UUID> actorIds = movements.stream()
                .map(StockMovement::getCreatedBy)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> userNames = resolveUserNames(actorIds);

        // Bước 5: chuyển từng dòng thẻ kho sang dạng dễ đọc.
        return page.map(m -> toReadableMovement(m, grByCode, poBriefById, dispatchByMovementId, orderCodeById, userNames));
    }

    // =========================================================================
    // Internal Helpers
    // =========================================================================

    /**
     * Chuyển một dòng thẻ kho sang dạng dễ đọc. Có 3 nhánh:
     * nhập mua hàng (gắn phiếu nhập, PO, nhà cung cấp), xuất kho (gắn đơn bán / phiếu xuất),
     * và các loại còn lại (làm sạch ghi chú, mã chứng từ chung).
     *
     * @param m                    dòng thẻ kho
     * @param grByCode             phiếu nhập theo mã phiếu
     * @param poBriefById          tóm tắt PO theo mã PO
     * @param dispatchByMovementId thông tin xuất kho đã giải mã theo mã dòng thẻ kho
     * @param orderCodeById        mã đơn bán theo id đơn
     * @param userNames            tên người thao tác theo id
     * @return dòng thẻ kho dạng dễ đọc
     */
    private ReadableStockMovementResponse toReadableMovement(
            StockMovement m,
            Map<String, GoodsReceipt> grByCode,
            Map<UUID, PurchaseOrderBriefView> poBriefById,
            Map<UUID, ParsedDispatchPayload> dispatchByMovementId,
            Map<UUID, String> orderCodeById,
            Map<UUID, String> userNames) {

        String actorName = m.getCreatedBy() != null ? userNames.get(m.getCreatedBy()) : null;
        MovementType type = m.getMovementType();

        // Nhánh 1 — nhập mua hàng: chứng từ là mã phiếu nhập, kèm PO và nhà cung cấp.
        if (type == MovementType.GOODS_RECEIPT) {
            String receiptCode = m.getReferenceId();
            GoodsReceipt gr = receiptCode != null ? grByCode.get(receiptCode) : null;
            PurchaseOrderBriefView po = gr != null ? poBriefById.get(gr.getPurchaseOrderId()) : null;

            String displayNote = buildGoodsReceiptNote(receiptCode, gr, po, m.getNote());
            return ReadableStockMovementResponse.builder()
                    .movementId(m.getMovementId())
                    .createdAt(m.getCreatedAt())
                    .movementType(type)
                    .movementTypeLabel(toVietnameseMovementType(type))
                    .quantity(m.getQuantity())
                    .balanceAfter(m.getBalanceAfter())
                    .referenceType(m.getReferenceType())
                    .documentCode(StringUtils.hasText(receiptCode) ? receiptCode : "NHẬP KHO")
                    .goodsReceiptId(gr != null ? gr.getGoodsReceiptId() : null)
                    .purchaseOrderId(gr != null ? gr.getPurchaseOrderId() : null)
                    .poCode(po != null ? po.poCode() : null)
                    .poStatus(po != null ? po.status() : null)
                    .supplierName(po != null ? po.supplierName() : null)
                    .actorId(m.getCreatedBy())
                    .actorName(actorName)
                    .displayNote(displayNote)
                    .build();
        }

        // Nhánh 2 — xuất kho giao hàng: chứng từ là mã đơn bán, không có thì dùng mã phiếu xuất rút gọn.
        if (type == MovementType.STOCK_DISPATCH) {
            ParsedDispatchPayload dispatch = dispatchByMovementId.getOrDefault(
                    m.getMovementId(), new ParsedDispatchPayload(null, null));
            String orderCode = dispatch.orderId() != null ? orderCodeById.get(dispatch.orderId()) : null;
            String shortDelivery = dispatch.deliveryId() != null
                    ? "Phiếu xuất #" + dispatch.deliveryId().toString().substring(0, 8)
                    : "Xuất giao hàng";

            String documentCode = StringUtils.hasText(orderCode) ? orderCode : shortDelivery;
            String displayNote = StringUtils.hasText(orderCode)
                    ? "Xuất kho giao hàng cho đơn " + orderCode
                    : "Xuất kho giao đơn hàng" + (dispatch.deliveryId() != null ? " (" + shortDelivery + ")" : "");

            return ReadableStockMovementResponse.builder()
                    .movementId(m.getMovementId())
                    .createdAt(m.getCreatedAt())
                    .movementType(type)
                    .movementTypeLabel(toVietnameseMovementType(type))
                    .quantity(m.getQuantity())
                    .balanceAfter(m.getBalanceAfter())
                    .referenceType(m.getReferenceType())
                    .documentCode(documentCode)
                    .deliveryId(dispatch.deliveryId())
                    .orderId(dispatch.orderId())
                    .orderCode(orderCode)
                    .actorId(m.getCreatedBy())
                    .actorName(actorName)
                    .displayNote(displayNote)
                    .build();
        }

        // Nhánh 3 — các loại còn lại (đầu kỳ, điều chỉnh, kiểm kê, trả hàng): làm sạch ghi chú và mã chứng từ.
        String cleanNote = sanitizeRawNote(m.getNote(), type);
        String docCode = formatGenericDocumentCode(m.getReferenceType(), m.getReferenceId());

        return ReadableStockMovementResponse.builder()
                .movementId(m.getMovementId())
                .createdAt(m.getCreatedAt())
                .movementType(type)
                .movementTypeLabel(toVietnameseMovementType(type))
                .quantity(m.getQuantity())
                .balanceAfter(m.getBalanceAfter())
                .referenceType(m.getReferenceType())
                .documentCode(docCode)
                .actorId(m.getCreatedBy())
                .actorName(actorName)
                .displayNote(cleanNote)
                .build();
    }

    /**
     * Dựng ghi chú cho dòng nhập mua hàng, ví dụ "Nhập kho từ NCC A (Đơn PO-001) — ghi chú phiếu".
     *
     * @param receiptCode  mã phiếu nhập
     * @param gr           phiếu nhập, có thể null
     * @param po           tóm tắt PO, có thể null
     * @param fallbackNote ghi chú gốc của thẻ kho
     * @return ghi chú hiển thị
     */
    private static String buildGoodsReceiptNote(
            String receiptCode, GoodsReceipt gr, PurchaseOrderBriefView po, String fallbackNote) {
        if (po != null) {
            StringBuilder sb = new StringBuilder("Nhập kho");
            if (StringUtils.hasText(po.supplierName())) {
                sb.append(" từ ").append(po.supplierName());
            }
            if (StringUtils.hasText(po.poCode())) {
                sb.append(" (Đơn ").append(po.poCode()).append(")");
            }
            if (gr != null && StringUtils.hasText(gr.getNote())) {
                sb.append(" — ").append(gr.getNote().trim());
            }
            return sb.toString();
        }
        if (StringUtils.hasText(receiptCode)) {
            return "Nhập kho theo phiếu " + receiptCode;
        }
        return sanitizeRawNote(fallbackNote, MovementType.GOODS_RECEIPT);
    }

    /**
     * Lấy deliveryId và orderId của dòng xuất kho: deliveryId từ {@code reference_id}, orderId từ ghi chú JSON.
     * Ghi chú hỏng thì bỏ qua, không làm lỗi cả trang.
     *
     * @param m dòng thẻ kho loại STOCK_DISPATCH
     * @return cặp (deliveryId, orderId), mỗi giá trị có thể null
     */
    private ParsedDispatchPayload parseDispatchPayload(StockMovement m) {
        UUID deliveryId = tryParseUuid(m.getReferenceId());
        UUID orderId = null;
        String raw = m.getNote();
        if (StringUtils.hasText(raw) && raw.trim().startsWith("{")) {
            try {
                JsonNode node = objectMapper.readTree(raw);
                if (deliveryId == null && node.hasNonNull("deliveryId")) {
                    deliveryId = tryParseUuid(node.get("deliveryId").asText());
                }
                if (node.hasNonNull("orderId")) {
                    orderId = tryParseUuid(node.get("orderId").asText());
                }
            } catch (Exception ex) {
                log.debug("Could not parse dispatch JSON note for movement {}", m.getMovementId());
            }
        }
        return new ParsedDispatchPayload(deliveryId, orderId);
    }

    /**
     * Làm sạch ghi chú: rỗng hoặc là chuỗi JSON kỹ thuật thì thay bằng tên loại biến động tiếng Việt.
     *
     * @param rawNote ghi chú gốc
     * @param type    loại biến động
     * @return ghi chú hiển thị
     */
    private static String sanitizeRawNote(String rawNote, MovementType type) {
        if (!StringUtils.hasText(rawNote)) {
            return toVietnameseMovementType(type);
        }
        String trimmed = rawNote.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return toVietnameseMovementType(type);
        }
        return trimmed;
    }

    /**
     * Dựng mã chứng từ cho các loại biến động khác: UUID được rút gọn "#xxxxxxxx",
     * không có mã thì dùng nhãn theo loại chứng từ (ĐIỀU CHỈNH, KIỂM KÊ, NHẬP EXCEL).
     *
     * @param referenceType loại chứng từ
     * @param referenceId   mã chứng từ
     * @return mã chứng từ hiển thị
     */
    private static String formatGenericDocumentCode(String referenceType, String referenceId) {
        if (StringUtils.hasText(referenceId)) {
            UUID asUuid = tryParseUuid(referenceId);
            if (asUuid != null) {
                return "#" + referenceId.substring(0, 8);
            }
            return referenceId;
        }
        if ("MANUAL_ADJUSTMENT".equalsIgnoreCase(referenceType)) {
            return "ĐIỀU CHỈNH";
        }
        if ("STOCK_COUNT".equalsIgnoreCase(referenceType)) {
            return "KIỂM KÊ";
        }
        if ("EXCEL_IMPORT".equalsIgnoreCase(referenceType)) {
            return "NHẬP EXCEL";
        }
        return "—";
    }

    /**
     * Đổi loại biến động sang nhãn tiếng Việt hiển thị trên thẻ kho.
     *
     * @param type loại biến động
     * @return nhãn tiếng Việt; null thì trả "Khác"
     */
    public static String toVietnameseMovementType(MovementType type) {
        if (type == null) return "Khác";
        return switch (type) {
            case INITIAL_IMPORT -> "Khởi tạo đầu kỳ";
            case GOODS_RECEIPT -> "Nhập mua hàng";
            case STOCK_DISPATCH -> "Xuất kho";
            case RETURN_IN -> "Khách trả hàng";
            case SUPPLIER_RETURN -> "Trả hàng NCC";
            case ADJUSTMENT_IN -> "Điều chỉnh tăng";
            case ADJUSTMENT_OUT -> "Điều chỉnh giảm";
        };
    }

    /**
     * Đổi nhóm lọc thẻ kho thành danh sách loại biến động.
     * INBOUND: nhập mua, đầu kỳ, khách trả; OUTBOUND: xuất kho, trả NCC; ADJUSTMENT: điều chỉnh tăng/giảm.
     *
     * @param group ALL | INBOUND | OUTBOUND | ADJUSTMENT
     * @return danh sách loại biến động; null nghĩa là lấy tất cả
     * @throws AppException INVALID_REQUEST_PARAM nếu nhóm không hợp lệ
     */
    private static List<MovementType> resolveMovementGroup(String group) {
        if (!StringUtils.hasText(group) || "ALL".equalsIgnoreCase(group.trim())) {
            return null;
        }
        return switch (group.trim().toUpperCase(Locale.ROOT)) {
            case "INBOUND" -> List.of(MovementType.GOODS_RECEIPT, MovementType.INITIAL_IMPORT, MovementType.RETURN_IN);
            case "OUTBOUND" -> List.of(MovementType.STOCK_DISPATCH, MovementType.SUPPLIER_RETURN);
            case "ADJUSTMENT" -> List.of(MovementType.ADJUSTMENT_IN, MovementType.ADJUSTMENT_OUT);
            default -> throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Nhóm biến động không hợp lệ (hỗ trợ ALL, INBOUND, OUTBOUND, ADJUSTMENT): " + group);
        };
    }

    /**
     * Xếp loại gợi ý hành động nhập hàng cho một SKU (logic cốt lõi của cột "Đang về" và thẻ KPI "Cần đặt").
     *
     *   - NONE — còn hàng (không hết, không sắp hết): không cần làm gì.
     *   - NEED_ORDER — hết hoặc sắp hết và không có hàng đang về: cần đặt mua.
     *   - INCOMING_PARTIAL — có hàng đang về nhưng dự kiến (khả dụng + đang về) vẫn ≤ 0 hoặc ≤ min: cần đặt thêm.
     *   - INCOMING_COVERED — hàng đang về đủ đưa dự kiến lên trên min: chỉ cần theo dõi PO.
     *
     * @param inv        dòng tồn kho; null nếu SKU chưa có dòng tồn ở kho chính
     * @param incomingQty tổng hàng đang về
     * @return mã gợi ý
     */
    private static String computeRestockHint(Inventory inv, BigDecimal incomingQty) {
        // SKU chưa có dòng tồn: chỉ phân biệt có hàng đang về hay không.
        if (inv == null) {
            return incomingQty.compareTo(BigDecimal.ZERO) > 0 ? "INCOMING_COVERED" : "NONE";
        }
        BigDecimal available = inv.getAvailableQty();
        BigDecimal min = safeQty(inv.getMinimumQty());
        boolean outOfStock = available.compareTo(BigDecimal.ZERO) <= 0;
        boolean lowStock = inv.isLowStock();

        // Bước 1: còn hàng → không cần hành động.
        if (!outOfStock && !lowStock) {
            return "NONE";
        }
        // Bước 2: hết/sắp hết mà không có PO nào đang về → cần đặt.
        if (incomingQty.compareTo(BigDecimal.ZERO) <= 0) {
            return "NEED_ORDER";
        }
        // Bước 3: có hàng đang về → xét dự kiến sau khi hàng về có thoát mức hết/sắp hết không.
        BigDecimal projected = available.add(incomingQty);
        boolean stillOutOrLow = projected.compareTo(BigDecimal.ZERO) <= 0
                || (min.compareTo(BigDecimal.ZERO) > 0 && projected.compareTo(min) <= 0);
        return stillOutOrLow ? "INCOMING_PARTIAL" : "INCOMING_COVERED";
    }

    /**
     * Tính số lượng còn thiếu để hiển thị "Thiếu X" trên bảng tồn kho.
     * Mục tiêu là ngưỡng max nếu có (> 0), không thì ngưỡng min.
     *
     * @param inv         dòng tồn kho
     * @param incomingQty tổng hàng đang về
     * @param hint        gợi ý đã tính bởi {@link #computeRestockHint}
     * @return số lượng còn thiếu; 0 nếu không cần đặt; tối thiểu 1 nếu hết hàng mà chưa cài ngưỡng
     */
    private static BigDecimal computeSuggestedOrderQty(Inventory inv, BigDecimal incomingQty, String hint) {
        // Không cần đặt thêm thì không gợi ý số lượng.
        if (inv == null || "NONE".equals(hint) || "INCOMING_COVERED".equals(hint)) {
            return BigDecimal.ZERO;
        }
        BigDecimal available = inv.getAvailableQty();
        BigDecimal min = safeQty(inv.getMinimumQty());
        BigDecimal max = inv.getMaximumQty();
        // Còn thiếu = mục tiêu − khả dụng − hàng đang về.
        BigDecimal target = (max != null && max.compareTo(BigDecimal.ZERO) > 0) ? max : min;
        BigDecimal deficit = target.subtract(available).subtract(incomingQty);
        if (deficit.compareTo(BigDecimal.ZERO) > 0) {
            return deficit;
        }
        // Chưa cài ngưỡng nhưng hết hàng (kể cả khi tính cả hàng đang về) → gợi ý tối thiểu 1.
        return available.add(incomingQty).compareTo(BigDecimal.ZERO) <= 0 ? BigDecimal.ONE : BigDecimal.ZERO;
    }

    /**
     * Lấy họ tên người dùng theo id; người không tìm thấy thì bỏ qua.
     *
     * @param userIds các id người dùng
     * @return map id → họ tên
     */
    private Map<UUID, String> resolveUserNames(Set<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, String> map = new HashMap<>();
        for (UUID uid : userIds) {
            try {
                UserSummaryDto user = iamApi.getUserById(uid);
                if (user != null && StringUtils.hasText(user.fullName())) {
                    map.put(uid, user.fullName());
                }
            } catch (Exception ex) {
                log.debug("User {} not found in IAM", uid);
            }
        }
        return map;
    }

    /**
     * Lấy mã đơn bán theo id qua module Sales; lỗi thì trả map rỗng để không làm hỏng cả trang thẻ kho.
     *
     * @param orderIds các id đơn bán
     * @return map id → mã đơn
     */
    private Map<UUID, String> safeGetOrderCodes(Set<UUID> orderIds) {
        try {
            Map<UUID, String> res = salesQueryService.getOrderCodesByIds(orderIds);
            return res != null ? res : Collections.emptyMap();
        } catch (Exception ex) {
            log.debug("Failed to resolve order codes for movements", ex);
            return Collections.emptyMap();
        }
    }

    /**
     * Đọc UUID từ chuỗi, trả null nếu chuỗi rỗng hoặc không phải UUID.
     *
     * @param raw chuỗi cần đọc
     * @return UUID hoặc null
     */
    private static UUID tryParseUuid(String raw) {
        if (!StringUtils.hasText(raw)) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Đổi số lượng null thành 0 để cộng trừ an toàn.
     *
     * @param qty số lượng
     * @return số lượng hoặc 0
     */
    private static BigDecimal safeQty(BigDecimal qty) {
        return qty != null ? qty : BigDecimal.ZERO;
    }

    /**
     * Thông tin giải mã từ dòng xuất kho.
     *
     * @param deliveryId mã phiếu giao/xuất
     * @param orderId    mã đơn bán
     */
    private record ParsedDispatchPayload(UUID deliveryId, UUID orderId) {}
}
