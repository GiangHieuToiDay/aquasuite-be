package com.aquasuite.ims.service.inventory.impl;
import com.aquasuite.ims.repository.inventory.StockReservationRepository;

import com.aquasuite.ims.dto.inventory.command.StockDispatchCommand;
import com.aquasuite.ims.dto.inventory.response.StockDispatchResult;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.inventory.StockReservationService.Reservation;
import com.aquasuite.ims.enums.inventory.MovementType;
import com.aquasuite.ims.event.inventory.LowStockAlertEvent;
import com.aquasuite.ims.entity.inventory.StockMovement;
import com.aquasuite.ims.exception.inventory.StockDispatchErrorCode;
import com.aquasuite.ims.repository.inventory.*;
import com.aquasuite.ims.exception.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class InventoryDispatchService {
    private final InventoryRepository inventories;
    private final StockMovementRepository movements;
    private final StockReservationRepository reservations;
    private final ObjectMapper json;
    private final CatalogLookupService catalog;
    private final ApplicationEventPublisher events;

    /**
     * Xuất hàng trong giao dịch của bên gọi, ưu tiên phần giữ của đúng dòng đơn rồi dùng tồn khả dụng.
     *
     * @param c lệnh xuất gồm đợt giao, dòng đơn, kho, số lượng và mã thao tác
     * @return mã tồn kho, số đã xuất và số lấy từ phần giữ
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockDispatchResult issue(StockDispatchCommand c) {
        if (c == null || c.operationId() == null || c.deliveryId() == null || c.orderId() == null
                || c.orderItemId() == null || c.variantId() == null || c.actorId() == null
                || !"WH_MAIN".equals(c.warehouseCode()) || c.quantity() == null || c.quantity().signum() <= 0
                || c.quantity().compareTo(new BigDecimal("9999999999.99")) > 0
                || c.quantity().stripTrailingZeros().scale() > 2 || c.orderedQty() == null
                || c.orderedQty().compareTo(c.quantity()) < 0
                || c.orderedQty().compareTo(new BigDecimal("9999999999.99")) > 0
                || c.orderedQty().stripTrailingZeros().scale() > 2) throw invalid();
        var normalized = new StockDispatchCommand(c.operationId(), c.deliveryId(), c.orderId(), c.orderItemId(), c.variantId(),
                c.warehouseCode(), c.quantity().stripTrailingZeros(), c.orderedQty().stripTrailingZeros(), c.actorId());
        String payload = encode(normalized);
        reservations.lock("stock-reservation:request:" + c.operationId());
        var prior = movements.findById(c.operationId());
        if (prior.isPresent()) {
            var p = prior.get();
            if (!payload.equals(p.getNote()) || p.getMovementType() != MovementType.STOCK_DISPATCH) throw conflict();
            var op = reservations.operation(c.operationId());
            BigDecimal consumed = BigDecimal.ZERO;
            if (!op.isEmpty()) {
                try { consumed = json.readValue(op.orElseThrow().getResultJson(), StockDispatchResult.class).consumedQty(); }
                catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
            }
            return new StockDispatchResult(p.getInventoryId(), c.quantity(), consumed);
        }
        if (!reservations.operation(c.operationId()).isEmpty()) throw conflict();
        reservations.lock("stock-reservation:line:" + c.orderId() + ":" + c.orderItemId());
        // Preserve unowned legacy holds; consume only the source line's recorded hold.
        reservations.lockInventories(c.variantId());
        if (!StockReservationServiceImpl.hasConsistentHolds(reservations.heldQuantities(c.variantId()), true)) {
            throw new AppException(StockDispatchErrorCode.INCONSISTENT_HOLDS);
        }
        var stock = inventories.findByVariantIdAndWarehouseCodeForUpdate(c.variantId(), c.warehouseCode())
                .orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND));
        var sku = catalog.getSkuSummary(c.variantId()).orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND));
        // This schema has no authoritative serial inventory. Do not pretend free-text serials were verified.
        if (Boolean.TRUE.equals(sku.serialTracking())) throw new AppException(StockDispatchErrorCode.SERIAL_NOT_SUPPORTED);
        List<Reservation> source = reservations.line(c.orderId(), c.orderItemId()).stream()
                .map(StockReservationServiceImpl::reservation).toList();
        if (source.stream().anyMatch(r -> !r.variantId().equals(c.variantId()))) throw conflict();
        var own = source.stream().filter(r -> r.warehouseCode().equals(c.warehouseCode())).findFirst().orElse(null);
        BigDecimal consumed = own == null ? BigDecimal.ZERO : own.heldQty().min(c.quantity());
        if (own != null && (source.size()!=1 || own.heldQty().subtract(consumed).add(own.consumedQty())
                .add(c.quantity()).add(own.releasedQty()).compareTo(own.requestedQty())>0))
            throw new AppException(StockDispatchErrorCode.RESERVATION_TARGET_CONFLICT);
        if (stock.getOnHandQty().compareTo(c.quantity()) < 0
                || stock.getAvailableQty().compareTo(c.quantity().subtract(consumed)) < 0) {
            throw new AppException(StockDispatchErrorCode.INSUFFICIENT_STOCK);
        }
        var result = new StockDispatchResult(stock.getInventoryId(), c.quantity(), consumed);
        if (own == null) {
            if (!source.isEmpty()) throw conflict();
            // Account for unreserved shipments too, so later UC29 cannot allocate already-issued units.
            var shipped = new Reservation(UUID.randomUUID(),c.orderId(),c.orderItemId(),c.variantId(),c.warehouseCode(),
                    c.orderedQty(),BigDecimal.ZERO,c.quantity(),BigDecimal.ZERO,c.orderedQty().subtract(c.quantity()));
            StockReservationServiceImpl.insert(reservations, shipped, stock.getInventoryId());
            reservations.record(c.operationId(), shipped.reservationId(), "CONSUME", payload, encode(result), BigDecimal.ZERO,
                    shipped.heldQty(),
                    c.actorId(),"Delivery " + c.deliveryId());
        }
        if (own != null) {
            BigDecimal heldAfter = own.heldQty().subtract(consumed);
            reservations.updateConsumedQuantities(own.reservationId(), heldAfter, own.consumedQty().add(c.quantity()));
            reservations.record(c.operationId(), own.reservationId(), "CONSUME", payload, encode(result), own.heldQty(),
                    heldAfter, c.actorId(), "Delivery " + c.deliveryId());
        }
        stock.setOnHandQty(stock.getOnHandQty().subtract(c.quantity()));
        stock.setReservedQty(stock.getReservedQty().subtract(consumed));
        inventories.saveAndFlush(stock);
        movements.saveAndFlush(StockMovement.builder().movementId(c.operationId()).inventoryId(stock.getInventoryId())
                .variantId(c.variantId()).movementType(MovementType.STOCK_DISPATCH).quantity(c.quantity().negate())
                .balanceAfter(stock.getOnHandQty()).referenceType("DELIVERY").referenceId(c.deliveryId().toString())
                .createdBy(c.actorId()).note(payload).build());
        if (stock.isLowStock()) events.publishEvent(new LowStockAlertEvent(stock.getVariantId(), stock.getOnHandQty(),
                stock.getAvailableQty(), stock.getMinimumQty()));
        return result;
    }

    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
    private AppException invalid() { return new AppException(CommonErrorCode.INVALID_REQUEST_PARAM); }
    private AppException conflict() { return new AppException(CommonErrorCode.DATA_INTEGRITY_VIOLATION); }
}
