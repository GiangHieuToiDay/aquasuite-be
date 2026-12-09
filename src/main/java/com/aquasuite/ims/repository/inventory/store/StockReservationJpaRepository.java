package com.aquasuite.ims.repository.inventory.store;

import com.aquasuite.ims.entity.inventory.Inventory;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface StockReservationJpaRepository extends Repository<Inventory, UUID> {
    String BALANCES = """
            select reservation_id as "reservationId", source_id as "orderId", source_line_id as "orderItemId",
                   variant_id as "variantId", warehouse_code as "warehouseCode", requested_qty as "requestedQty",
                   held_qty as "heldQty", consumed_qty as "consumedQty", released_qty as "releasedQty",
                   greatest(requested_qty - sum(held_qty + consumed_qty + released_qty)
                     over(partition by source_type, source_id, source_line_id), 0) as "waitingQty"
            from public.stock_reservations
            """;

    @Query(value = """
            select variant_id as "variantId", warehouse_code as "warehouseCode", on_hand_qty as "onHandQty",
                   reserved_qty as "reservedQty", greatest(on_hand_qty-reserved_qty,0) as "availableQty"
            from public.inventories where variant_id=:variantId order by warehouse_code
            """, nativeQuery = true)
    List<StockRow> stockByVariant(@Param("variantId") UUID variantId);

    @Query(value = """
            select inventory_id from public.inventories
            where variant_id=:variantId order by inventory_id for update
            """, nativeQuery = true)
    List<UUID> lockInventories(@Param("variantId") UUID variantId);

    @Query(value = """
            select not exists (
              select 1 from public.inventories i where i.variant_id=:variantId and i.reserved_qty <>
                (select coalesce(sum(r.held_qty),0) from public.stock_reservations r where r.inventory_id=i.inventory_id)
            )
            """, nativeQuery = true)
    boolean reconciled(@Param("variantId") UUID variantId);

    @Query(value = """
            select not exists (
              select 1 from public.inventories i where i.variant_id=:variantId and (i.reserved_qty < 0 or
                i.reserved_qty < (select coalesce(sum(r.held_qty),0)
                    from public.stock_reservations r where r.inventory_id=i.inventory_id))
            )
            """, nativeQuery = true)
    boolean coversRecordedHolds(@Param("variantId") UUID variantId);

    @Query(value = """
            select 1 from (select pg_advisory_xact_lock(hashtextextended(:key,0))) as locked
            """, nativeQuery = true)
    int lock(@Param("key") String key);

    @Query(value = """
            select payload, cast(result as text) as "resultJson"
            from public.stock_reservation_operations where request_id=:id
            """, nativeQuery = true)
    Optional<OperationRow> operation(@Param("id") UUID id);

    @Query(value = BALANCES + """
            where source_type='ORDER' and source_id=:orderId and source_line_id=:itemId order by reservation_id
            """, nativeQuery = true)
    List<ReservationRow> line(@Param("orderId") UUID orderId, @Param("itemId") UUID itemId);

    @Query(value = "select * from (" + BALANCES + ") balances where \"reservationId\"=:id", nativeQuery = true)
    Optional<ReservationRow> reservation(@Param("id") UUID id);

    @Query(value = BALANCES + """
            where source_type='ORDER' and source_id=:id order by source_line_id, warehouse_code
            """, nativeQuery = true)
    List<ReservationRow> order(@Param("id") UUID id);

    @Modifying
    @Query(value = """
            insert into public.stock_reservations(reservation_id,inventory_id,source_type,source_id,
                source_line_id,variant_id,warehouse_code,requested_qty,held_qty,consumed_qty,released_qty)
            values(:id,:inventoryId,'ORDER',:orderId,:itemId,:variantId,:warehouse,:requested,:held,:consumed,:released)
            """, nativeQuery = true)
    void insert(@Param("id") UUID id, @Param("inventoryId") UUID inventoryId, @Param("orderId") UUID orderId,
                @Param("itemId") UUID itemId, @Param("variantId") UUID variantId, @Param("warehouse") String warehouse,
                @Param("requested") BigDecimal requested, @Param("held") BigDecimal held,
                @Param("consumed") BigDecimal consumed, @Param("released") BigDecimal released);

    @Modifying
    @Query(value = """
            update public.stock_reservations set held_qty=:held,released_qty=:released,updated_at=current_timestamp
            where reservation_id=:id
            """, nativeQuery = true)
    void quantities(@Param("id") UUID id, @Param("held") BigDecimal held, @Param("released") BigDecimal released);

    @Modifying
    @Query(value = """
            update public.stock_reservations
            set held_qty=held_qty-:fromHold,consumed_qty=consumed_qty+:issued,updated_at=current_timestamp
            where reservation_id=:id
            """, nativeQuery = true)
    void consume(@Param("id") UUID id, @Param("fromHold") BigDecimal fromHold, @Param("issued") BigDecimal issued);

    @Modifying
    @Query(value = """
            update public.stock_reservations set requested_qty=:requested,updated_at=current_timestamp
            where source_type='ORDER' and source_id=:orderId and source_line_id=:itemId
            """, nativeQuery = true)
    void updateRequestedQty(@Param("orderId") UUID orderId, @Param("itemId") UUID itemId,
                            @Param("requested") BigDecimal requested);

    @Modifying
    @Query(value = """
            insert into public.stock_reservation_operations(request_id,reservation_id,action,payload,result,
                held_before,held_after,actor_id,reason)
            values(:requestId,:id,:action,:payload,cast(:result as jsonb),:before,:after,:actorId,:reason)
            """, nativeQuery = true)
    void record(@Param("requestId") UUID requestId, @Param("id") UUID id, @Param("action") String action,
                @Param("payload") String payload, @Param("result") String result, @Param("before") BigDecimal before,
                @Param("after") BigDecimal after, @Param("actorId") UUID actorId, @Param("reason") String reason);

    @Query(value = """
            select request_id as "requestId", action, held_before as "heldBefore", held_after as "heldAfter",
                   actor_id as "actorId", reason, created_at as "createdAt"
            from public.stock_reservation_operations where reservation_id=:id order by created_at,request_id
            """, nativeQuery = true)
    List<ActivityRow> history(@Param("id") UUID id);

    interface StockRow {
        UUID getVariantId();
        String getWarehouseCode();
        BigDecimal getOnHandQty();
        BigDecimal getReservedQty();
        BigDecimal getAvailableQty();
    }

    interface ReservationRow {
        UUID getReservationId();
        UUID getOrderId();
        UUID getOrderItemId();
        UUID getVariantId();
        String getWarehouseCode();
        BigDecimal getRequestedQty();
        BigDecimal getHeldQty();
        BigDecimal getConsumedQty();
        BigDecimal getReleasedQty();
        BigDecimal getWaitingQty();
    }

    interface OperationRow {
        String getPayload();
        String getResultJson();
    }

    interface ActivityRow {
        UUID getRequestId();
        String getAction();
        BigDecimal getHeldBefore();
        BigDecimal getHeldAfter();
        UUID getActorId();
        String getReason();
        Instant getCreatedAt();
    }
}
