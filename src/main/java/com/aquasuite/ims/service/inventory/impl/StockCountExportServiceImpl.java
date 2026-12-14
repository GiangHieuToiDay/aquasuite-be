package com.aquasuite.ims.service.inventory.impl;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.inventory.request.StockCountExportRequest;
import com.aquasuite.ims.dto.inventory.response.StockCountExportResult;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.enums.inventory.StockCountExportScope;
import com.aquasuite.ims.enums.inventory.StockCountStatus;
import com.aquasuite.ims.event.inventory.StockCountExportedEvent;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.inventory.StockCountExportErrorCode;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.StockCountExportService;
import com.aquasuite.ims.service.inventory.StockCountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class StockCountExportServiceImpl implements StockCountExportService {
    private static final String DEFAULT_WAREHOUSE = "WH_MAIN";
    private static final int MAX_ROWS = 10_000;
    private static final ZoneId EXPORT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")
            .withZone(EXPORT_ZONE);
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
            .withZone(EXPORT_ZONE);
    private static final int HEADER_ROW = 8;

    private final InventoryRepository inventories;
    private final StockCountService stockCounts;
    private final CatalogLookupService catalog;
    private final IamQueryService iam;
    private final ApplicationEventPublisher events;

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public StockCountExportResult export(StockCountExportRequest request, UUID actorUserId) {
        if (actorUserId == null) {
            throw new AppException(CommonErrorCode.UNAUTHORIZED);
        }
        var scope = request.scope() == null ? StockCountExportScope.FILTERED_INVENTORY : request.scope();
        Instant exportedAt = Instant.now();
        ExportData data = scope == StockCountExportScope.STOCK_COUNT ? readSlip(request) : readInventory(request);
        if (data.rows().isEmpty()) {
            throw new AppException(StockCountExportErrorCode.NO_ROWS);
        }
        var actor = iam.getUserById(actorUserId);
        String exporterName = StringUtils.hasText(actor.fullName()) ? actor.fullName().strip() : actor.username();
        byte[] content = writeWorkbook(data, scope, request.blindCount(), exporterName, exportedAt);
        events.publishEvent(new StockCountExportedEvent(UUID.randomUUID(), actorUserId, request.stockCountId(),
                data.warehouse(), scope, request.blindCount(), data.rows().size(), exportedAt));
        String safeWarehouse = data.warehouse().replaceAll("[^A-Za-z0-9_-]", "_");
        return new StockCountExportResult(
                "Phieu_Kiem_Ke_Kho_" + safeWarehouse + "_" + FILE_TIME.format(exportedAt) + ".xlsx", content);
    }

    private ExportData readInventory(StockCountExportRequest request) {
        if (request.stockCountId() != null) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        String warehouse = request.warehouseCode() == null ? DEFAULT_WAREHOUSE : request.warehouseCode();
        String keyword = request.keyword() == null ? "" : request.keyword().strip().toLowerCase(Locale.ROOT);
        Map<UUID, CatalogSkuSummaryDto> skus = catalog.getAllActiveSkus().stream()
                .filter(sku -> keyword.isEmpty() || contains(sku.sku(), keyword)
                        || contains(sku.productName(), keyword) || contains(sku.variantName(), keyword))
                .collect(Collectors.toMap(CatalogSkuSummaryDto::variantId, Function.identity()));
        List<ExportRow> rows = new ArrayList<>();
        if (skus.isEmpty()) {
            return new ExportData(warehouse, null, null, rows);
        }
        var page = inventories.findByWarehouseCode(warehouse, PageRequest.of(0, 250, Sort.by("inventoryId")));
        while (true) {
            for (Inventory inventory : page) {
                var sku = skus.get(inventory.getVariantId());
                if (sku == null || !matchesStockFilter(inventory, request)) {
                    continue;
                }
                requireWithinLimit(rows.size() + 1);
                rows.add(new ExportRow(inventory.getVariantId(), sku, inventory.getOnHandQty(),
                        inventory.getReservedQty()));
            }
            if (!page.hasNext()) {
                break;
            }
            page = inventories.findByWarehouseCode(warehouse, page.nextPageable());
        }
        return new ExportData(warehouse, null, null, rows);
    }

    private ExportData readSlip(StockCountExportRequest request) {
        if (request.stockCountId() == null || request.status() != null || request.lowStockOnly()
                || (request.keyword() != null && !request.keyword().isBlank())) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        var slip = stockCounts.getStockCountDetail(request.stockCountId());
        if (slip.status() != StockCountStatus.DRAFT && slip.status() != StockCountStatus.PENDING_APPROVAL) {
            throw new AppException(StockCountExportErrorCode.INVALID_SLIP_STATE);
        }
        if (request.warehouseCode() != null && !request.warehouseCode().equals(slip.warehouseCode())) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM);
        }
        requireWithinLimit(slip.items().size());
        if (slip.items().isEmpty()) {
            return new ExportData(slip.warehouseCode(), slip.stockCountCode(), slip.note(), List.of());
        }
        var ids = slip.items().stream().map(item -> item.variantId()).distinct().toList();
        var skus = catalog.getSkuSummaries(ids);
        Map<UUID, BigDecimal> reserved = request.blindCount() ? Map.of()
                : inventories.findByVariantIdInAndWarehouseCode(ids, slip.warehouseCode()).stream()
                        .collect(Collectors.toMap(Inventory::getVariantId, Inventory::getReservedQty));
        var rows = slip.items().stream()
                .map(item -> new ExportRow(item.variantId(), skus.get(item.variantId()),
                        item.systemQty(), reserved.get(item.variantId())))
                .toList();
        return new ExportData(slip.warehouseCode(), slip.stockCountCode(), slip.note(), rows);
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }

    private boolean matchesStockFilter(Inventory inventory, StockCountExportRequest request) {
        boolean lowStock = inventory.isLowStock();
        if (request.lowStockOnly() && !lowStock) {
            return false;
        }
        if (request.status() == null) {
            return true;
        }
        if (inventory.getAvailableQty().signum() <= 0) {
            return request.status() == InventoryStockStatus.OUT_OF_STOCK;
        }
        return request.status() == (lowStock ? InventoryStockStatus.LOW_STOCK : InventoryStockStatus.IN_STOCK);
    }

    private void requireWithinLimit(int rows) {
        if (rows > MAX_ROWS) {
            throw new AppException(StockCountExportErrorCode.TOO_MANY_ROWS, MAX_ROWS);
        }
    }

    private byte[] writeWorkbook(ExportData data, StockCountExportScope scope, boolean blind,
                                 String exporterName, Instant exportedAt) {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Phiếu kiểm kê");
            metadata(sheet, 0, "Kho", data.warehouse());
            metadata(sheet, 1, "Thời điểm xuất", DISPLAY_TIME.format(exportedAt) + " (GMT+7)");
            metadata(sheet, 2, "Người xuất", exporterName);
            metadata(sheet, 3, "Phạm vi", switch (scope) {
                case FILTERED_INVENTORY -> "Danh sách tồn kho theo bộ lọc hiện tại";
                case STOCK_COUNT -> "Danh sách hàng theo phiếu kiểm kê";
            });
            metadata(sheet, 4, "Chế độ", blind ? "Kiểm kê mù" : "Kiểm kê thường");
            if (data.slipCode() != null) {
                metadata(sheet, 5, "Mã phiếu", data.slipCode());
                if (!blind) {
                    metadata(sheet, 6, "Ghi chú phiếu", data.slipNote());
                    metadata(sheet, 7, "Nguồn số lượng", "Tồn hệ thống theo phiếu, đang giữ tại thời điểm xuất");
                }
            }

            var columns = new ArrayList<>(List.of("STT", "Mã SKU", "Tên sản phẩm", "Đơn vị tính", "Quản lý Serial", "Kho"));
            if (!blind) {
                columns.addAll(List.of("Tồn hệ thống", "Đang giữ"));
            }
            columns.add("Tồn thực tế");
            if (!blind) {
                columns.add("Chênh lệch");
            }
            columns.add("Lý do / Ghi chú");

            var heading = workbook.createCellStyle();
            var bold = workbook.createFont();
            bold.setBold(true);
            heading.setFont(bold);
            heading.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
            heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Row header = sheet.createRow(HEADER_ROW);
            int[] widths = {7, 24, 38, 14, 18, 16};
            for (int i = 0; i < columns.size(); i++) {
                var cell = header.createCell(i);
                cell.setCellValue(columns.get(i));
                cell.setCellStyle(heading);
                int width = i < widths.length ? widths[i] : i == columns.size() - 1 ? 35 : 17;
                sheet.setColumnWidth(i, width * 256);
            }
            sheet.createFreezePane(0, HEADER_ROW + 1);
            for (int i = 0; i < data.rows().size(); i++) {
                writeRow(sheet.createRow(HEADER_ROW + i + 1), i + 1, data.rows().get(i), data.warehouse(), blind);
            }
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException | RuntimeException failure) {
            log.error("Failed to generate stock count workbook for warehouse={}", data.warehouse(), failure);
            throw new AppException(StockCountExportErrorCode.WORKBOOK_FAILED);
        }
    }

    private void writeRow(Row row, int number, ExportRow value, String warehouse, boolean blind) {
        var sku = value.sku();
        row.createCell(0).setCellValue(number);
        row.createCell(1).setCellValue(sku == null ? value.variantId().toString() : sku.sku());
        if (sku != null) {
            row.createCell(2).setCellValue(sku.productName() != null ? sku.productName() : sku.variantName());
            row.createCell(3).setCellValue(sku.unit());
            if (sku.serialTracking() != null) {
                row.createCell(4).setCellValue(sku.serialTracking() ? "Có" : "Không");
            }
        }
        row.createCell(5).setCellValue(warehouse);
        if (blind) {
            row.createCell(6);
            row.createCell(7);
            return;
        }
        if (value.systemQty() != null) {
            row.createCell(6).setCellValue(value.systemQty().doubleValue());
        }
        if (value.reservedQty() != null) {
            row.createCell(7).setCellValue(value.reservedQty().doubleValue());
        }
        row.createCell(8);
        if (value.systemQty() != null) {
            int excelRow = row.getRowNum() + 1;
            row.createCell(9).setCellFormula("IF(I" + excelRow + "=\"\",\"\",I" + excelRow + "-G" + excelRow + ")");
        } else {
            row.createCell(9);
        }
        row.createCell(10);
    }

    private void metadata(Sheet sheet, int index, String label, String value) {
        Row row = sheet.createRow(index);
        row.createCell(0).setCellValue(label);
        row.createCell(2).setCellValue(value);
        sheet.addMergedRegion(new CellRangeAddress(index, index, 0, 1));
        sheet.addMergedRegion(new CellRangeAddress(index, index, 2, 5));
    }

    private record ExportData(String warehouse, String slipCode, String slipNote, List<ExportRow> rows) {}

    private record ExportRow(UUID variantId, CatalogSkuSummaryDto sku, BigDecimal systemQty, BigDecimal reservedQty) {}
}
