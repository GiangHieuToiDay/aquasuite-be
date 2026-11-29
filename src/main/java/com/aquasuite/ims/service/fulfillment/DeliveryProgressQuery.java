package com.aquasuite.ims.service.fulfillment;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Read-only delivery quantities, keyed by the scalar sales order-item ID. */
public interface DeliveryProgressQuery {
    Map<UUID, BigDecimal> deliveredQuantities(UUID orderId);
}
