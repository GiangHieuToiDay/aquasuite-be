package com.aquasuite.ims.service.fulfillment.impl;

import com.aquasuite.ims.repository.fulfillment.DeliveryItemRepository;
import com.aquasuite.ims.service.fulfillment.DeliveryProgressQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeliveryProgressQueryImpl implements DeliveryProgressQuery {
    private final DeliveryItemRepository items;

    /**
     * Đọc tổng số lượng giao thành công từ repository để đối chiếu tiến độ từng dòng.
     *
     * @param orderId mã định danh đơn hàng
     * @return số lượng đã giao theo mã dòng đơn
     */
    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> deliveredQuantities(UUID orderId) {
        Map<UUID, BigDecimal> quantities = new HashMap<>();
        for (var item : items.sumQuantitiesByOrderAndStatus(orderId, "DELIVERED")) {
            quantities.put(item.getOrderItemId(), item.getDeliveredQty());
        }
        return quantities;
    }
}
