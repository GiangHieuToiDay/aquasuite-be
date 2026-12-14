package com.aquasuite.ims.listener.audit;

import com.aquasuite.ims.entity.audit.AuditLog;
import com.aquasuite.ims.event.inventory.StockCountExportedEvent;
import com.aquasuite.ims.repository.audit.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class StockCountExportAuditListener {
    private final AuditLogRepository auditLogs;

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onExport(StockCountExportedEvent event) {
        Map<String, Object> data = new HashMap<>();
        data.put("warehouseCode", event.warehouseCode());
        data.put("scope", event.scope().name());
        data.put("blindCount", event.blindCount());
        data.put("rowCount", event.rowCount());
        if (event.stockCountId() != null) {
            data.put("stockCountId", event.stockCountId());
        }

        AuditLog audit = new AuditLog();
        audit.setAuditId(event.eventId());
        audit.setUserId(event.actorId());
        audit.setEntityType("STOCK_COUNT_EXPORT");
        audit.setEntityId(event.stockCountId() != null ? event.stockCountId() : event.eventId());
        audit.setAction("EXPORT_STOCK_COUNT");
        audit.setNewData(data);
        audit.setCreatedAt(event.occurredAt());
        auditLogs.save(audit);
    }
}
