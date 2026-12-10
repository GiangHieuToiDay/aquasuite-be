package com.aquasuite.ims.repository.sales;

import com.aquasuite.ims.entity.sales.Order;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReservationRepository extends Repository<Order, UUID> {
    @Query(value = """
            select 1 from (select pg_advisory_xact_lock(hashtextextended(:key, 0))) as locked
            """, nativeQuery = true)
    int lockRequest(@Param("key") String key);

    @Query(value = """
            select selection as lines, pricing, reservation_value as "value",
                   warehouse_code as "warehouseCode", actor_id as "actorId"
            from public.sales_reservation_requests where order_id = :orderId
            """, nativeQuery = true)
    Optional<SelectionRow> selection(@Param("orderId") UUID orderId);

    @Modifying
    @Query(value = """
            insert into public.sales_reservation_requests(order_id,selection,pricing,reservation_value,actor_id)
            values(:orderId,:lines,:pricing,:value,:actorId)
            """, nativeQuery = true)
    void insertSelection(@Param("orderId") UUID orderId, @Param("lines") String lines,
                         @Param("pricing") String pricing, @Param("value") BigDecimal value,
                         @Param("actorId") UUID actorId);

    @Modifying
    @Query(value = """
            update public.sales_reservation_requests
            set selection=:lines,pricing=:pricing,reservation_value=:value,actor_id=:actorId
            where order_id=:orderId
            """, nativeQuery = true)
    void updateSelection(@Param("orderId") UUID orderId, @Param("lines") String lines,
                         @Param("pricing") String pricing, @Param("value") BigDecimal value,
                         @Param("actorId") UUID actorId);

    @Modifying
    @Query(value = """
            update public.sales_reservation_requests set warehouse_code=:warehouse
            where order_id=:orderId and warehouse_code is null
            """, nativeQuery = true)
    void setWarehouse(@Param("orderId") UUID orderId, @Param("warehouse") String warehouse);

    @Query(value = "select payload from public.sales_reservation_operations where request_id=:id", nativeQuery = true)
    Optional<String> operation(@Param("id") UUID id);

    @Modifying
    @Query(value = """
            insert into public.sales_reservation_operations(request_id,order_id,payload,actor_id)
            values(:id,:orderId,:payload,:actorId)
            """, nativeQuery = true)
    void recordOperation(@Param("id") UUID id, @Param("orderId") UUID orderId,
                         @Param("payload") String payload, @Param("actorId") UUID actorId);

    @Modifying
    @Query(value = """
            insert into public.sales_reservation_operations(request_id,order_id,actor_id,created_at,payload)
            values(:id,:orderId,:actorId,:createdAt,:payload)
            """, nativeQuery = true)
    void recordRelease(@Param("id") UUID id, @Param("orderId") UUID orderId, @Param("actorId") UUID actorId,
                       @Param("createdAt") Instant createdAt, @Param("payload") String payload);

    @Query(value = """
            select allocation_id as id, order_id as "orderId", status, error_code as "errorCode"
            from public.sales_reservation_allocations where order_id=:orderId
            order by created_at desc,allocation_id desc limit 1
            """, nativeQuery = true)
    Optional<AllocationRow> latestAllocation(@Param("orderId") UUID orderId);

    @Modifying
    @Query(value = """
            update public.sales_reservation_allocations
            set status='DONE',error_code=null,updated_at=now() where order_id=:orderId and status='FAILED'
            """, nativeQuery = true)
    void clearFailures(@Param("orderId") UUID orderId);

    @Modifying
    @Query(value = """
            insert into public.sales_reservation_allocations(allocation_id,order_id)
            select :id,r.order_id from public.sales_reservation_requests r where r.order_id=:orderId
            on conflict(allocation_id) do nothing
            """, nativeQuery = true)
    void enqueue(@Param("id") UUID id, @Param("orderId") UUID orderId);

    @Query(value = """
            select allocation_id as id,order_id as "orderId",status,error_code as "errorCode"
            from public.sales_reservation_allocations where allocation_id=:id
            """, nativeQuery = true)
    Optional<AllocationRow> findAllocation(@Param("id") UUID id);

    @Query(value = """
            select allocation_id as id,order_id as "orderId",status,error_code as "errorCode"
            from public.sales_reservation_allocations where allocation_id=:id for update skip locked
            """, nativeQuery = true)
    Optional<AllocationRow> lockAllocation(@Param("id") UUID id);

    @Modifying
    @Query(value = """
            update public.sales_reservation_allocations
            set status='DONE',attempts=attempts+1,error_code=null,updated_at=now() where allocation_id=:id
            """, nativeQuery = true)
    void completeAllocation(@Param("id") UUID id);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(value = """
            update public.sales_reservation_allocations
            set status='FAILED',attempts=attempts+1,error_code=:errorCode,
                next_attempt_at=now() + make_interval(secs => :delaySeconds),updated_at=now()
            where allocation_id=:id and status <> 'DONE'
            """, nativeQuery = true)
    void failAllocation(@Param("id") UUID id, @Param("errorCode") String errorCode,
                        @Param("delaySeconds") int delaySeconds);

    @Query(value = """
            select allocation_id from public.sales_reservation_allocations
            where status in (:statuses) and next_attempt_at<=now()
            order by next_attempt_at,allocation_id limit :batchSize
            """, nativeQuery = true)
    List<UUID> dueAllocations(@Param("statuses") Collection<String> statuses, @Param("batchSize") int batchSize);

    interface SelectionRow {
        String getLines();
        String getPricing();
        BigDecimal getValue();
        String getWarehouseCode();
        UUID getActorId();
    }

    interface AllocationRow {
        UUID getId();
        UUID getOrderId();
        String getStatus();
        String getErrorCode();
    }
}
