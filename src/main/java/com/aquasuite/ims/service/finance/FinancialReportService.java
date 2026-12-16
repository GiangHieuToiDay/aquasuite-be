package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.response.DebtAgingReportResponse;
import com.aquasuite.ims.dto.finance.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.finance.response.PnlDrilldownItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.RevenueReportResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Service tính toán các báo cáo tài chính cho Kế toán & Chủ cửa hàng (UC-24):
 * Doanh thu đa chiều, Kết quả HĐKD (Mẫu B02-DNN), Drill-down chứng từ,
 * Phân tích Tuổi nợ (AR/AP) và Định giá Tồn kho.
 */
public interface FinancialReportService {

    RevenueReportResponse getRevenueReport(LocalDate from, LocalDate to, String groupBy);

    PnlReportResponse getPnlReport(LocalDate from, LocalDate to);

    List<PnlDrilldownItemResponse> getPnlDrilldown(String lineCode, LocalDate from, LocalDate to);

    DebtAgingReportResponse getDebtAgingReport(String type, LocalDate asOfDate);

    InventoryValuationReportResponse getInventoryValuationReport(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            String keyword);
}
