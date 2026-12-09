package com.aquasuite.ims.repository.fulfillment.store;

import com.aquasuite.ims.entity.fulfillment.Delivery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DeliveryIssueJpaRepository extends Repository<Delivery, UUID> {
    @Query(value = """
            select 1 from (select pg_advisory_xact_lock(hashtextextended(:key,0))) as locked
            """, nativeQuery = true)
    int lockRequest(@Param("key") String key);

    @Query("select d.orderId from Delivery d where d.deliveryId = :id")
    Optional<UUID> orderId(@Param("id") UUID id);

    @Query("select coalesce(max(d.batchNo), 0) + 1 from Delivery d where d.orderId = :orderId")
    int nextBatch(@Param("orderId") UUID orderId);

    @Query("""
            select (count(d) > 0) from Delivery d where d.orderId = :orderId and
              ((d.confirmedAt is null and d.deliveryStatus not in ('DRAFT','CANCELLED'))
                or (d.confirmedAt is not null and d.deliveryStatus in ('DRAFT','CANCELLED')))
            """)
    boolean hasAmbiguousLegacy(@Param("orderId") UUID orderId);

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
