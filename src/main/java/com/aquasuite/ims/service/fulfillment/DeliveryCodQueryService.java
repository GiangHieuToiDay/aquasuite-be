package com.aquasuite.ims.service.fulfillment;

import com.aquasuite.ims.dto.fulfillment.response.DeliveryCodSnapshot;
import com.aquasuite.ims.dto.fulfillment.response.OrderDeliverySnapshot;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeliveryCodQueryService {
    Optional<DeliveryCodSnapshot> find(UUID id);

    Optional<DeliveryCodSnapshot> lock(UUID id);

    List<OrderDeliverySnapshot> findByOrderId(UUID orderId);

    List<OrderDeliverySnapshot> lockByOrderId(UUID orderId);
}
