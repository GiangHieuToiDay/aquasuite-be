package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;

import java.time.LocalDate;

/** Tổng hợp báo cáo phân tích doanh thu theo thời gian, kênh bán, loại đơn, danh mục, thương hiệu và top SKU. */
public interface RevenueReportService {

    /**
     * Lập báo cáo phân tích doanh thu cho khoảng ngày [from, to] theo giờ Việt Nam.
     *
     * @param from        ngày bắt đầu (bao gồm), mặc định ngày đầu tháng của {@code to}
     * @param to          ngày kết thúc (bao gồm), mặc định hôm nay giờ Việt Nam
     * @param granularity độ phân giải chuỗi xu hướng ({@code DAY}, {@code WEEK}, {@code MONTH}), mặc định {@code DAY}
     * @param basis       cơ sở doanh thu ({@code ORDER}: đơn đã xác nhận, {@code INVOICE}: hóa đơn ISSUED), mặc định {@code ORDER}
     * @param channel     lọc kênh bán ({@code COUNTER}, {@code ONLINE}, {@code DIRECT_SALES}), null để lấy tất cả
     * @param orderType   lọc loại đơn ({@code RETAIL}, {@code PROJECT}), null để lấy tất cả
     * @param topLimit    số lượng top SKU trả về (1..50), mặc định 10
     */
    RevenueReportResponse getRevenueReport(
            LocalDate from,
            LocalDate to,
            ReportGranularity granularity,
            ReportRevenueBasis basis,
            String channel,
            String orderType,
            Integer topLimit);

    /** Kết xuất báo cáo phân tích doanh thu sang file Excel (.xlsx) hoặc PDF (.pdf). */
    ExportedReportFile exportRevenueReport(
            LocalDate from,
            LocalDate to,
            ReportGranularity granularity,
            ReportRevenueBasis basis,
            String channel,
            String orderType,
            Integer topLimit,
            ReportExportFormat format);
}
