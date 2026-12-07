package com.aquasuite.ims.controller.dashboard;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.service.dashboard.InventoryValuationReportService;
import com.aquasuite.ims.service.dashboard.RevenueReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/** Các API báo cáo phân tích kinh doanh thuộc FE-11 dưới {@code /api/v1/dashboard/reports}. */
@RestController
@RequestMapping("/api/v1/dashboard/reports")
@RequiredArgsConstructor
public class DashboardReportController {
    private final RevenueReportService revenueReportService;
    private final InventoryValuationReportService inventoryValuationReportService;

    /**
     * Báo cáo phân tích doanh thu theo thời gian, kênh bán, loại đơn, danh mục, thương hiệu và top SKU.
     *
     * @param from        ngày bắt đầu (yyyy-MM-dd), mặc định ngày đầu tháng của {@code to}
     * @param to          ngày kết thúc (yyyy-MM-dd), mặc định hôm nay theo giờ Việt Nam
     * @param granularity độ phân giải chuỗi xu hướng (DAY | WEEK | MONTH), mặc định DAY
     * @param basis       cơ sở doanh thu (ORDER | INVOICE), mặc định ORDER
     * @param channel     lọc kênh bán (COUNTER | ONLINE | DIRECT_SALES), bỏ trống để lấy tất cả
     * @param orderType   lọc loại đơn (RETAIL | PROJECT), bỏ trống để lấy tất cả
     * @param topLimit    số lượng top SKU biến thể (1..50), mặc định 10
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
     * Báo cáo định giá tồn kho theo kho, danh mục, thương hiệu, cảnh báo tồn chậm và bảng chi tiết SKU.
     *
     * @param warehouseCode  mã kho cần lọc (bỏ trống lấy tất cả)
     * @param categoryId     ID danh mục cần lọc
     * @param brandId        ID thương hiệu cần lọc
     * @param stockStatus    trạng thái tồn kho (IN_STOCK | LOW_STOCK | OUT_OF_STOCK)
     * @param costBasis      cơ sở đơn giá vốn (CATALOG_COST | WEIGHTED_RECEIPT_COST), mặc định CATALOG_COST
     * @param slowMovingDays ngưỡng ngày không xuất kho để cảnh báo tồn chậm (1..365), mặc định 90
     * @param onlyInStock    chỉ hiển thị SKU còn tồn vật lý ở bảng chi tiết (mặc định true; tự động false khi lọc OUT_OF_STOCK)
     * @param keyword        từ khóa tìm theo SKU, tên sản phẩm, tên biến thể
     * @param sortBy         trường sắp xếp (onHandCostValue | retailValue | onHandQty | daysSinceLastOutbound | sku)
     * @param direction      chiều sắp xếp (desc | asc)
     * @param page           chỉ số trang (>= 0), mặc định 0
     * @param size           số dòng mỗi trang (1..100), mặc định 20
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
}
