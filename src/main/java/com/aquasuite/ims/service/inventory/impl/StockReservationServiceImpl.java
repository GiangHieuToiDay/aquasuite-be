package com.aquasuite.ims.service.inventory.impl;

import com.aquasuite.ims.service.inventory.StockReservationService;
import com.aquasuite.ims.dto.inventory.response.SkuReservationStock;
import com.aquasuite.ims.event.inventory.LowStockAlertEvent;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.exception.inventory.InventoryErrorCode;
import com.aquasuite.ims.exception.inventory.ReservationErrorCode;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.StockReservationRepository;
import com.aquasuite.ims.exception.AppException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockReservationServiceImpl implements StockReservationService {
    private final InventoryRepository inventories;
    private final StockReservationRepository store;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;
    private static final BigDecimal MAX = new BigDecimal("9999999999.99");

    /**
     * Giữ hàng theo dòng và giới hạn số giữ tăng thêm bằng tồn khả dụng.
     *
     * @param c lệnh giữ hàng theo dòng đơn và kho
     * @return trạng thái bản ghi giữ hàng
     */
    @Override
    @Transactional
    public Reservation reserve(Reserve c) {
        return allocate(c,false,false);
    }

    /**
     * Giữ hàng cho đơn đủ cọc sau khi đối chiếu tổng tồn giữ với sổ theo dòng.
     *
     * @param c lệnh giữ hàng theo dòng đơn và kho
     * @return trạng thái bản ghi giữ hàng
     */
    @Override
    @Transactional
    public Reservation reserveForDeposit(Reserve c) {
        return allocate(c,true,false);
    }

    /**
     * Giữ sau cọc và bảo toàn phần tồn giữ legacy khi tổng giữ đủ bao phủ sổ theo dòng.
     *
     * @param c lệnh giữ hàng theo dòng đơn và kho
     * @return trạng thái bản ghi giữ hàng
     */
    @Override
    @Transactional
    public Reservation reserveDeferredDeposit(Reserve c) {
        return allocate(c,true,true);
    }

    /**
     * Tính phần còn cần giữ, khóa tồn và ghi số đã giữ cùng lịch sử thao tác.
     *
     * @param c lệnh giữ hàng theo dòng đơn và kho
     * @param checked true để đối chiếu tồn giữ với sổ
     * @param preserveLegacy true để bảo toàn phần giữ tổng hợp chưa gắn dòng
     * @return trạng thái bản ghi giữ hàng
     */
    private Reservation allocate(Reserve c, boolean checked, boolean preserveLegacy) {
        if (c == null || c.requestId() == null || c.orderId() == null || c.orderItemId() == null
                || c.variantId() == null || c.actorId() == null || c.warehouseCode() == null
                || c.warehouseCode().isBlank() || c.warehouseCode().length() > 50) invalid();
        quantity(c.requestedQty());
        String warehouse = c.warehouseCode().trim();
        Reserve normalized = new Reserve(c.requestId(), c.orderId(), c.orderItemId(), c.variantId(), warehouse,
                c.requestedQty().stripTrailingZeros(), c.actorId());
        String payload = "RESERVE:" + encode(normalized);
        Reservation replay = replay(c.requestId(), payload);
        if (replay != null) return replay;
        sourceLock(c.orderId(), c.orderItemId());
        List<Reservation> line = store.line(c.orderId(), c.orderItemId()).stream().map(StockReservationServiceImpl::reservation).toList();
        if (line.stream().anyMatch(r -> !r.variantId().equals(c.variantId())
                || r.requestedQty().compareTo(c.requestedQty()) != 0)) conflict();
        if (checked) {
            store.lockInventories(c.variantId());
            if (!hasConsistentHolds(store.heldQuantities(c.variantId()), preserveLegacy)) {
                throw new AppException(ReservationErrorCode.INCONSISTENT);
            }
        }
        Inventory inventory = inventory(c.variantId(), warehouse);
        BigDecimal allocated = line.stream().map(r -> r.heldQty().add(r.consumedQty()).add(r.releasedQty()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal increment = c.requestedQty().subtract(allocated).max(BigDecimal.ZERO)
                .min(inventory.getAvailableQty().max(BigDecimal.ZERO));
        Reservation existing = line.stream().filter(r -> r.warehouseCode().equals(warehouse)).findFirst().orElse(null);
        BigDecimal before = existing == null ? BigDecimal.ZERO : existing.heldQty();
        Reservation result = new Reservation(existing == null ? UUID.randomUUID() : existing.reservationId(),
                c.orderId(), c.orderItemId(), c.variantId(), warehouse, c.requestedQty(), before.add(increment),
                existing == null ? BigDecimal.ZERO : existing.consumedQty(),
                existing == null ? BigDecimal.ZERO : existing.releasedQty(),
                c.requestedQty().subtract(allocated).subtract(increment).max(BigDecimal.ZERO));
        if (existing == null) insert(store, result, inventory.getInventoryId());
        else store.quantities(result.reservationId(), result.heldQty(), result.releasedQty());
        inventory.setReservedQty(inventory.getReservedQty().add(increment));
        inventories.saveAndFlush(inventory);
        store.record(c.requestId(), result.reservationId(), "RESERVE", payload, encode(result), before,
                result.heldQty(), c.actorId(), null);
        if (increment.signum() > 0 && inventory.isLowStock()) {
            events.publishEvent(new LowStockAlertEvent(inventory.getVariantId(), inventory.getOnHandQty(),
                    inventory.getAvailableQty(), inventory.getMinimumQty()));
        }
        return result;
    }

    /**
     * Nhả phần hàng đang giữ về tồn khả dụng và ghi lịch sử RELEASE.
     *
     * @param c lệnh nhả hàng gồm mã bản ghi, số lượng và lý do
     * @return bản ghi giữ hàng sau khi nhả
     */
    @Override
    @Transactional
    public Reservation release(Release c) {
        if (c == null || c.requestId() == null || c.reservationId() == null || c.actorId() == null
                || c.reason() == null || c.reason().isBlank() || c.reason().length() > 500) invalid();
        quantity(c.quantity());
        String payload = "RELEASE:" + encode(new Release(c.requestId(), c.reservationId(),
                c.quantity().stripTrailingZeros(), c.reason().trim(), c.actorId()));
        Reservation replay = replay(c.requestId(), payload);
        if (replay != null) return replay;
        Reservation first = required(c.reservationId());
        sourceLock(first.orderId(), first.orderItemId());
        Inventory inventory = inventory(first.variantId(), first.warehouseCode());
        Reservation current = required(c.reservationId());
        if (c.quantity().compareTo(current.heldQty()) > 0) {
            throw new AppException(ReservationErrorCode.EXCESS_RELEASE);
        }
        if (inventory.getReservedQty().compareTo(c.quantity()) < 0) {
            throw new AppException(ReservationErrorCode.INCONSISTENT);
        }
        Reservation result = new Reservation(current.reservationId(), current.orderId(), current.orderItemId(),
                current.variantId(), current.warehouseCode(), current.requestedQty(),
                current.heldQty().subtract(c.quantity()), current.consumedQty(), current.releasedQty().add(c.quantity()),
                current.waitingQty());
        store.quantities(result.reservationId(), result.heldQty(), result.releasedQty());
        inventory.setReservedQty(inventory.getReservedQty().subtract(c.quantity()));
        inventories.saveAndFlush(inventory);
        store.record(c.requestId(), result.reservationId(), "RELEASE", payload, encode(result), current.heldQty(),
                result.heldQty(), c.actorId(), c.reason().trim());
        return result;
    }

    /**
     * Đồng bộ mục tiêu giữ của dòng đã chỉnh sửa và nhả phần đang giữ vượt mục tiêu.
     *
     * @param requestId mã thao tác đồng bộ
     * @param orderId mã định danh đơn hàng
     * @param orderItemId mã dòng đơn
     * @param variantId mã biến thể hàng
     * @param targetActiveQty mục tiêu gồm lượng đang giữ và đã xuất
     * @param reason lý do đồng bộ
     * @param actorId mã người thực hiện
     */
    @Override
    @Transactional
    public void syncOrderLineTarget(UUID requestId, UUID orderId, UUID orderItemId, UUID variantId,
                                    BigDecimal targetActiveQty, String reason, UUID actorId) {
        if (requestId == null || orderId == null || orderItemId == null || variantId == null
                || actorId == null || targetActiveQty == null || targetActiveQty.signum() < 0
                || targetActiveQty.compareTo(MAX) > 0 || targetActiveQty.stripTrailingZeros().scale() > 2
                || reason == null || reason.isBlank() || reason.length() > 500) {
            invalid();
        }
        sourceLock(orderId, orderItemId);
        List<Reservation> line = store.line(orderId, orderItemId).stream().map(StockReservationServiceImpl::reservation).toList();
        if (line.isEmpty()) return;
        store.lockInventories(variantId);

        BigDecimal normalizedTarget = targetActiveQty.stripTrailingZeros();
        BigDecimal consumed = line.stream().map(Reservation::consumedQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (normalizedTarget.compareTo(consumed) < 0) conflict();

        BigDecimal held = line.stream().map(Reservation::heldQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal excess = held.add(consumed).subtract(normalizedTarget).max(BigDecimal.ZERO);
        int idx = 0;
        for (Reservation r : line) {
            if (excess.signum() == 0) break;
            BigDecimal toRelease = r.heldQty().min(excess);
            if (toRelease.signum() > 0) {
                UUID releaseKey = UUID.nameUUIDFromBytes(
                        ("draft-sync-release:" + requestId + ":" + r.reservationId() + ":" + idx)
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                release(new Release(releaseKey, r.reservationId(), toRelease, reason.trim(), actorId));
                excess = excess.subtract(toRelease);
            }
            idx++;
        }

        List<Reservation> refreshed = store.line(orderId, orderItemId).stream().map(StockReservationServiceImpl::reservation).toList();
        BigDecimal afterHeld = refreshed.stream().map(Reservation::heldQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal afterConsumed = refreshed.stream().map(Reservation::consumedQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal afterReleased = refreshed.stream().map(Reservation::releasedQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal requestedTarget = normalizedTarget.add(afterReleased)
                .max(afterHeld.add(afterConsumed).add(afterReleased));
        if (requestedTarget.signum() > 0) {
            store.updateRequestedQty(orderId, orderItemId, requestedTarget);
        }
    }

    /**
     * Đọc tồn theo kho cho một biến thể.
     *
     * @param variantId mã biến thể hàng
     * @return số lượng tồn và giữ theo kho
     */
    @Override
    @Transactional(readOnly = true)
    public List<SkuReservationStock> stockByVariant(UUID variantId) {
        if (variantId == null) invalid();
        return store.stockByVariant(variantId).stream()
                .map(row -> new SkuReservationStock(row.getVariantId(), row.getWarehouseCode(),
                        row.getOnHandQty(), row.getReservedQty(),
                        row.getOnHandQty().subtract(row.getReservedQty()).max(BigDecimal.ZERO)))
                .toList();
    }

    /**
     * Đọc các bản ghi giữ hàng của đơn.
     *
     * @param orderId mã định danh đơn hàng
     * @return danh sách bản ghi theo dòng và kho
     */
    @Override
    @Transactional(readOnly = true)
    public List<Reservation> findByOrder(UUID orderId) {
        if (orderId == null) invalid();
        return store.order(orderId).stream().map(StockReservationServiceImpl::reservation).toList();
    }

    /**
     * Đọc các thao tác đã ghi cho một bản ghi giữ hàng.
     *
     * @param reservationId mã bản ghi giữ hàng
     * @return lịch sử thao tác
     */
    @Override
    @Transactional(readOnly = true)
    public List<Activity> history(UUID reservationId) {
        if (reservationId == null) invalid();
        required(reservationId);
        return store.history(reservationId).stream()
                .map(row -> new Activity(row.getRequestId(), reservationId, row.getAction(), row.getHeldBefore(),
                        row.getHeldAfter(), row.getActorId(), row.getReason(), row.getCreatedAt()))
                .toList();
    }

    private void sourceLock(UUID order, UUID item) { store.lock("stock-reservation:line:" + order + ":" + item); }
    private Inventory inventory(UUID variant, String warehouse) {
        return inventories.findByVariantIdAndWarehouseCodeForUpdate(variant, warehouse)
                .orElseThrow(() -> new AppException(InventoryErrorCode.INVENTORY_NOT_FOUND, variant));
    }
    private Reservation required(UUID id) {
        Reservation result = store.reservation(id).map(StockReservationServiceImpl::reservation).orElse(null);
        if (result == null) throw new AppException(ReservationErrorCode.NOT_FOUND);
        return result;
    }
    private Reservation replay(UUID request, String payload) {
        store.lock("stock-reservation:request:" + request);
        var prior = store.operation(request);
        if (prior.isEmpty()) return null;
        if (!prior.orElseThrow().getPayload().equals(payload)) conflict();
        try { return json.readValue(prior.orElseThrow().getResultJson(), Reservation.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Invalid reservation ledger result", e); }
    }
    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot serialize reservation ledger", e); }
    }
    private void quantity(BigDecimal value) {
        if (value == null || value.signum() <= 0 || value.compareTo(MAX) > 0
                || value.stripTrailingZeros().scale() > 2) invalid();
    }
    private void invalid() { throw new AppException(ReservationErrorCode.INVALID); }
    private void conflict() { throw new AppException(ReservationErrorCode.CONFLICT); }

    static Reservation reservation(StockReservationRepository.ReservationRow row) {
        BigDecimal waiting = row.getRequestedQty().subtract(row.getLineHeldQty())
                .subtract(row.getLineConsumedQty()).subtract(row.getLineReleasedQty()).max(BigDecimal.ZERO);
        return new Reservation(row.getReservationId(), row.getOrderId(), row.getOrderItemId(), row.getVariantId(),
                row.getWarehouseCode(), row.getRequestedQty(), row.getHeldQty(), row.getConsumedQty(),
                row.getReleasedQty(), waiting);
    }

    static boolean hasConsistentHolds(List<StockReservationRepository.HeldQuantityRow> quantities,
                                      boolean preserveLegacy) {
        return quantities.stream().allMatch(row -> {
            BigDecimal recorded = row.getRecordedHeldQty() == null ? BigDecimal.ZERO : row.getRecordedHeldQty();
            BigDecimal reserved = row.getReservedQty();
            int comparison = reserved.compareTo(recorded);
            return preserveLegacy ? reserved.signum() >= 0 && comparison >= 0 : comparison == 0;
        });
    }

    static void insert(StockReservationRepository repository, Reservation row, UUID inventoryId) {
        repository.insert(row.reservationId(), inventoryId, row.orderId(), row.orderItemId(), row.variantId(),
                row.warehouseCode(), row.requestedQty(), row.heldQty(), row.consumedQty(), row.releasedQty());
    }
}
