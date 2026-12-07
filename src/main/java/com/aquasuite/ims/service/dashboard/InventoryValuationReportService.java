package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;

import java.util.UUID;

/** Tổng hợp báo cáo định giá tồn kho theo kho, danh mục, thương hiệu và chi tiết SKU (FE-11). */
public interface InventoryValuationReportService {

    /**
     * Lập báo cáo định giá tồn kho tại thời điểm hiện tại.
     *
     * @param warehouseCode  mã kho cần lọc (tùy chọn)
     * @param categoryId     ID danh mục cần lọc (tùy chọn)
     * @param brandId        ID thương hiệu cần lọc (tùy chọn)
     * @param stockStatus    trạng thái tồn kho (IN_STOCK | LOW_STOCK | OUT_OF_STOCK), tùy chọn
     * @param costBasis      cơ sở giá vốn (CATALOG_COST | WEIGHTED_RECEIPT_COST), mặc định CATALOG_COST
     * @param slowMovingDays ngưỡng ngày không xuất kho để đánh dấu tồn chậm (1..365), mặc định 90
     * @param onlyInStock    chỉ hiển thị SKU có on_hand_qty > 0 ở bảng chi tiết (mặc định true; tự động false nếu lọc OUT_OF_STOCK)
     * @param keyword        từ khóa tìm theo SKU, tên sản phẩm, tên biến thể
     * @param sortBy         cột sắp xếp (onHandCostValue | retailValue | onHandQty | daysSinceLastOutbound | sku)
     * @param direction      chiều sắp xếp (desc | asc)
     * @param page           chỉ số trang (>= 0), mặc định 0
     * @param size           số dòng mỗi trang (1..100), mặc định 20
     */
    InventoryValuationReportResponse getInventoryValuationReport(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            InventoryStockStatus stockStatus,
            InventoryCostBasis costBasis,
            Integer slowMovingDays,
            Boolean onlyInStock,
            String keyword,
            String sortBy,
            String direction,
            Integer page,
            Integer size);

    /**
     * Kết xuất báo cáo định giá tồn kho sang Excel (.xlsx — tối đa 5.000 SKU khớp bộ lọc)
     * hoặc PDF (.pdf — A4 ngang, Top 50 SKU có giá trị cao nhất).
     */
    ExportedReportFile exportInventoryValuationReport(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            InventoryStockStatus stockStatus,
            InventoryCostBasis costBasis,
            Integer slowMovingDays,
            Boolean onlyInStock,
            String keyword,
            String sortBy,
            String direction,
            ReportExportFormat format);
}
