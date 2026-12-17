package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface PurchaseOrderItemRepository extends JpaRepository<PurchaseOrderItem, UUID> {

    interface LastPurchase {
        UUID getVariantId();
        UUID getSupplierId();
        java.math.BigDecimal getUnitCost();
        java.time.OffsetDateTime getConfirmedAt();
    }

    @Query(value = """
            SELECT DISTINCT ON (i.variant_id, p.supplier_id)
                i.variant_id AS "variantId", p.supplier_id AS "supplierId",
                i.unit_cost AS "unitCost", p.confirmed_at AS "confirmedAt"
            FROM purchase_order_items i JOIN purchase_orders p USING (purchase_order_id)
            WHERE i.variant_id IN (:ids) AND p.status IN ('CONFIRMED','PARTIALLY_RECEIVED','COMPLETED')
              AND p.confirmed_at IS NOT NULL
            ORDER BY i.variant_id, p.supplier_id, p.confirmed_at DESC, p.purchase_order_id
            """, nativeQuery = true)
    List<LastPurchase> latestPurchases(@Param("ids") Collection<UUID> ids);

    List<PurchaseOrderItem> findByPurchaseOrderPurchaseOrderId(UUID purchaseOrderId);

    @Query("SELECT poi FROM PurchaseOrderItem poi WHERE poi.variantId IN :variantIds AND poi.purchaseOrder.status IN :statuses")
    List<PurchaseOrderItem> findOpenItemsByVariantIds(
            @Param("variantIds") Collection<UUID> variantIds,
            @Param("statuses") Collection<PurchaseOrderStatus> statuses
    );

    @Query("SELECT poi FROM PurchaseOrderItem poi WHERE poi.variantId = :variantId AND poi.purchaseOrder.status IN :statuses")
    List<PurchaseOrderItem> findOpenItemsByVariantId(
            @Param("variantId") UUID variantId,
            @Param("statuses") Collection<PurchaseOrderStatus> statuses
    );

    @Query("""
            SELECT poi FROM PurchaseOrderItem poi
            JOIN FETCH poi.purchaseOrder po
            WHERE poi.variantId IN :variantIds
              AND po.status IN :statuses
            ORDER BY po.createdAt DESC
            """)
    List<PurchaseOrderItem> findItemsWithOrderByVariantIdsAndStatuses(
            @Param("variantIds") Collection<UUID> variantIds,
            @Param("statuses") Collection<PurchaseOrderStatus> statuses
    );

    @Query("""
            SELECT poi FROM PurchaseOrderItem poi
            JOIN FETCH poi.purchaseOrder po
            WHERE po.status IN :statuses
            """)
    List<PurchaseOrderItem> findAllItemsWithOrderByStatuses(
            @Param("statuses") Collection<PurchaseOrderStatus> statuses
    );

    long countByVariantId(UUID variantId);
}