package com.aquasuite.ims.repository.inventory;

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

public interface StockReservationRepository extends Repository<Inventory, UUID> {
    String BALANCES = """
            select reservation_id as "reservationId", source_id as "orderId", source_line_id as "orderItemId",
                   variant_id as "variantId", warehouse_code as "warehouseCode", requested_qty as "requestedQty",
                   held_qty as "heldQty", consumed_qty as "consumedQty", released_qty as "releasedQty",
                   sum(held_qty) over source_line as "lineHeldQty",
                   sum(consumed_qty) over source_line as "lineConsumedQty",
                   sum(released_qty) over source_line as "lineReleasedQty"
            from public.stock_reservations
            """;

    String LINE_WINDOW = " window source_line as (partition by source_type, source_id, source_line_id) ";

    @Query(value = """
            select variant_id as "variantId", warehouse_code as "warehouseCode", on_hand_qty as "onHandQty",
                   reserved_qty as "reservedQty"
            from public.inventories where variant_id=:variantId order by warehouse_code
            """, nativeQuery = true)
    List<StockRow> stockByVariant(@Param("variantId") UUID variantId);

    @Query(value = """
            select inventory_id from public.inventories
            where variant_id=:variantId order by inventory_id for update
            """, nativeQuery = true)
    List<UUID> lockInventories(@Param("variantId") UUID variantId);

    @Query(value = """
            select i.reserved_qty as "reservedQty", sum(r.held_qty) as "recordedHeldQty"
            from public.inventories i
            left join public.stock_reservations r on r.inventory_id = i.inventory_id
            where i.variant_id = :variantId
            group by i.inventory_id, i.reserved_qty
            """, nativeQuery = true)
    List<HeldQuantityRow> heldQuantities(@Param("variantId") UUID variantId);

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
            where source_type='ORDER' and source_id=:orderId and source_line_id=:itemId
            """ + LINE_WINDOW + " order by reservation_id", nativeQuery = true)
    List<ReservationRow> line(@Param("orderId") UUID orderId, @Param("itemId") UUID itemId);

    @Query(value = "select * from (" + BALANCES + LINE_WINDOW + ") balances where \"reservationId\"=:id", nativeQuery = true)
    Optional<ReservationRow> reservation(@Param("id") UUID id);

    @Query(value = BALANCES + """
            where source_type='ORDER' and source_id=:id
            """ + LINE_WINDOW + " order by source_line_id, warehouse_code", nativeQuery = true)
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
            set held_qty=:held,consumed_qty=:consumed,updated_at=current_timestamp
            where reservation_id=:id
            """, nativeQuery = true)
    void updateConsumedQuantities(@Param("id") UUID id, @Param("held") BigDecimal held,
                                  @Param("consumed") BigDecimal consumed);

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
    }

    interface HeldQuantityRow {
        BigDecimal getReservedQty();
        BigDecimal getRecordedHeldQty();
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
        BigDecimal getLineHeldQty();
        BigDecimal getLineConsumedQty();
        BigDecimal getLineReleasedQty();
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
