package com.aquasuite.ims.controller.dashboard;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.service.dashboard.InventoryValuationReportService;
import com.aquasuite.ims.service.dashboard.RevenueReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/** Các API báo cáo phân tích kinh doanh và xuất Excel/PDF thuộc FE-11 dưới {@code /api/v1/dashboard/reports}. */
@RestController
@RequestMapping("/api/v1/dashboard/reports")
@RequiredArgsConstructor
public class DashboardReportController {
    private final RevenueReportService revenueReportService;
    private final InventoryValuationReportService inventoryValuationReportService;

    /**
     * Báo cáo phân tích doanh thu theo thời gian, kênh bán, loại đơn, danh mục, thương hiệu và top SKU.
     */
    @GetMapping("/revenue")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ApiResponse<RevenueReportResponse> revenueReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) ReportGranularity granularity,
            @RequestParam(required = false) ReportRevenueBasis basis,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String orderType,
            @RequestParam(required = false) Integer topLimit) {
        return ApiResponse.ok(revenueReportService.getRevenueReport(
                from, to, granularity, basis, channel, orderType, topLimit));
    }

    /**
     * Xuất báo cáo phân tích doanh thu sang file Excel (.xlsx) hoặc PDF (.pdf).
     */
    @GetMapping("/revenue/export")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ResponseEntity<byte[]> exportRevenueReport(
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) ReportGranularity granularity,
            @RequestParam(required = false) ReportRevenueBasis basis,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String orderType,
            @RequestParam(required = false) Integer topLimit) {
        ExportedReportFile file = revenueReportService.exportRevenueReport(
                from, to, granularity, basis, channel, orderType, topLimit, ReportExportFormat.parse(format));
        return downloadResponse(file);
    }

    /**
     * Báo cáo định giá tồn kho theo kho, danh mục, thương hiệu, cảnh báo tồn chậm và bảng chi tiết SKU.
     */
    @GetMapping("/inventory-valuation")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ApiResponse<InventoryValuationReportResponse> inventoryValuationReport(
            @RequestParam(required = false) String warehouseCode,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) InventoryStockStatus stockStatus,
            @RequestParam(required = false) InventoryCostBasis costBasis,
            @RequestParam(required = false) Integer slowMovingDays,
            @RequestParam(required = false) Boolean onlyInStock,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(inventoryValuationReportService.getInventoryValuationReport(
                warehouseCode, categoryId, brandId, stockStatus, costBasis,
                slowMovingDays, onlyInStock, keyword, sortBy, direction, page, size));
    }

    /**
     * Xuất báo cáo định giá tồn kho sang Excel (.xlsx — toàn bộ SKU khớp bộ lọc)
     * hoặc PDF (.pdf — A4 ngang, Top 50 SKU giá trị cao nhất).
     */
    @GetMapping("/inventory-valuation/export")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ResponseEntity<byte[]> exportInventoryValuationReport(
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) String warehouseCode,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) InventoryStockStatus stockStatus,
            @RequestParam(required = false) InventoryCostBasis costBasis,
            @RequestParam(required = false) Integer slowMovingDays,
            @RequestParam(required = false) Boolean onlyInStock,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction) {
        ExportedReportFile file = inventoryValuationReportService.exportInventoryValuationReport(
                warehouseCode, categoryId, brandId, stockStatus, costBasis,
                slowMovingDays, onlyInStock, keyword, sortBy, direction, ReportExportFormat.parse(format));
        return downloadResponse(file);
    }

    private static ResponseEntity<byte[]> downloadResponse(ExportedReportFile file) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }
}
