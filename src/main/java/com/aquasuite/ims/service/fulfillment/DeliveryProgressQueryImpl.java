package com.aquasuite.ims.service.fulfillment;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeliveryProgressQueryImpl implements DeliveryProgressQuery {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> deliveredQuantities(UUID orderId) {
        Map<UUID, BigDecimal> quantities = new HashMap<>();
        jdbc.query("""
                SELECT i.order_item_id, sum(i.quantity) AS delivered_qty
                FROM public.delivery_items i JOIN public.deliveries d USING (delivery_id)
                WHERE d.order_id = ? AND d.delivery_status = 'DELIVERED'
                GROUP BY i.order_item_id
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs ->
                quantities.put(rs.getObject("order_item_id", UUID.class), rs.getBigDecimal("delivered_qty")), orderId);
        return quantities;
    }
}
