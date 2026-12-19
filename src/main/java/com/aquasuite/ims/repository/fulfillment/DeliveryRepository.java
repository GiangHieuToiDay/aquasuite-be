package com.aquasuite.ims.repository.fulfillment;

import com.aquasuite.ims.entity.fulfillment.Delivery;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID>, JpaSpecificationExecutor<Delivery> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Delivery d where d.deliveryId = :id")
    Optional<Delivery> lockById(@Param("id") UUID id);

    List<Delivery> findByOrderIdOrderByCreatedAtAsc(UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Delivery d where d.orderId = :orderId order by d.createdAt asc")
    List<Delivery> lockByOrderId(@Param("orderId") UUID orderId);

    @Query("select distinct d.orderId from Delivery d where d.orderId in :orderIds and d.deliveryStatus = 'FAILED'")
    List<UUID> findOrderIdsWithFailedDelivery(@Param("orderIds") Collection<UUID> orderIds);

    List<Delivery> findByOrderIdInOrderByUpdatedAtDesc(Collection<UUID> orderIds);

    @Query(value = """
            select 1 from (select pg_advisory_xact_lock(hashtextextended(:key,0))) as locked
            """, nativeQuery = true)
    int lockRequest(@Param("key") String key);

    @Query("select d.orderId from Delivery d where d.deliveryId = :id")
    Optional<UUID> orderId(@Param("id") UUID id);

    @Query("select max(d.batchNo) from Delivery d where d.orderId = :orderId")
    Optional<Integer> maxBatchNo(@Param("orderId") UUID orderId);

    boolean existsByOrderIdAndConfirmedAtIsNullAndDeliveryStatusNotIn(UUID orderId, Collection<String> statuses);

    boolean existsByOrderIdAndConfirmedAtIsNotNullAndDeliveryStatusIn(UUID orderId, Collection<String> statuses);

    @Query("""
            select i.orderItemId as orderItemId, sum(i.quantity) as quantity
            from DeliveryItem i join Delivery d on d.deliveryId = i.deliveryId
            where d.orderId = :orderId and d.confirmedAt is not null group by i.orderItemId
            """)
    List<IssuedQuantity> issued(@Param("orderId") UUID orderId);

    @Query("""
            select i.orderItemId as orderItemId, sum(i.quantity) as quantity
            from DeliveryItem i join Delivery d on d.deliveryId = i.deliveryId
            where d.salesInvoiceId = :invoiceId and d.confirmedAt is not null group by i.orderItemId
            """)
    List<IssuedQuantity> issuedForInvoice(@Param("invoiceId") UUID invoiceId);

    @Query("""
            select d.deliveryId as deliveryId, d.codAmount as amount from Delivery d
            where d.orderId = :orderId and d.confirmedAt is not null and d.codRequired = true
            """)
    List<CommitmentRow> commitments(@Param("orderId") UUID orderId);

    interface IssuedQuantity {
        UUID getOrderItemId();
        BigDecimal getQuantity();
    }

    interface CommitmentRow {
        UUID getDeliveryId();
        BigDecimal getAmount();
    }
}
