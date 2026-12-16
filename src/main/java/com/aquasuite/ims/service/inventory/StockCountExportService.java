package com.aquasuite.ims.service.inventory;

import com.aquasuite.ims.dto.inventory.request.StockCountExportRequest;
import com.aquasuite.ims.dto.inventory.response.StockCountExportResult;

import java.util.UUID;

public interface StockCountExportService {
    StockCountExportResult export(StockCountExportRequest request, UUID actorUserId);
}
