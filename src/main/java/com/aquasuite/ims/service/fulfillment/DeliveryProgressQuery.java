package com.aquasuite.ims.service.fulfillment;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tra cứu số lượng giao thành công theo mã dòng đơn.
 */
public interface DeliveryProgressQuery {
    /**
     * Tổng hợp số lượng từ các đợt đã giao thành công.
     *
     * @param orderId mã định danh đơn hàng
     * @return số lượng đã giao theo mã dòng đơn
     */
    Map<UUID, BigDecimal> deliveredQuantities(UUID orderId);

    Set<UUID> findOrderIdsWithFailedDelivery(Collection<UUID> orderIds);
}
