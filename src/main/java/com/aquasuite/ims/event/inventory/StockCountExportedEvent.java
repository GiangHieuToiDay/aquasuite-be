package com.aquasuite.ims.event.inventory;

import com.aquasuite.ims.enums.inventory.StockCountExportScope;

import java.time.Instant;
import java.util.UUID;

public record StockCountExportedEvent(
        UUID eventId,
        UUID actorId,
        UUID stockCountId,
        String warehouseCode,
        StockCountExportScope scope,
        boolean blindCount,
        int rowCount,
        Instant occurredAt
) {}
