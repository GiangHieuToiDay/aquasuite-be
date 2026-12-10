package com.aquasuite.ims.repository.fulfillment;

import com.aquasuite.ims.entity.fulfillment.DeliveryItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface DeliveryItemRepository extends JpaRepository<DeliveryItem, UUID> {
    List<DeliveryItem> findByDeliveryIdOrderByDeliveryItemId(UUID deliveryId);

    @Query(value = """
            SELECT i.order_item_id AS "orderItemId", sum(i.quantity) AS "deliveredQty"
            FROM public.delivery_items i JOIN public.deliveries d USING (delivery_id)
            WHERE d.order_id = :orderId AND d.delivery_status = :status
            GROUP BY i.order_item_id
            """, nativeQuery = true)
    /**
     * Tổng hợp số lượng theo dòng đơn, chỉ tính các đợt ở trạng thái DELIVERED.
     *
     * @param orderId mã định danh đơn hàng
     * @return số lượng đã giao theo từng dòng đơn
     */
    List<DeliveredQuantity> sumQuantitiesByOrderAndStatus(@Param("orderId") UUID orderId, @Param("status") String status);

    interface DeliveredQuantity {
        UUID getOrderItemId();
        BigDecimal getDeliveredQty();
    }
}
