package com.aquasuite.ims.controller.dashboard;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.service.dashboard.RevenueReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Các API báo cáo phân tích kinh doanh thuộc FE-11 dưới {@code /api/v1/dashboard/reports}. */
@RestController
@RequestMapping("/api/v1/dashboard/reports")
@RequiredArgsConstructor
public class DashboardReportController {
    private final RevenueReportService revenueReportService;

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
}
