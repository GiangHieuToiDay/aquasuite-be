package com.aquasuite.ims.event.fulfillment;

import java.util.UUID;

/** A delivery was committed successfully; this is not an order-completion decision. */
public record DeliveryCompleted(UUID deliveryId, UUID orderId) {}
