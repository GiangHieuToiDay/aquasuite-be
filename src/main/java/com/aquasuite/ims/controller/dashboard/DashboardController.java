package com.aquasuite.ims.controller.dashboard;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;
import com.aquasuite.ims.service.dashboard.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService dashboardService;

    /**
     * Dashboard tổng quan của Shop Owner.
     *
     * @param from ngày bắt đầu (yyyy-MM-dd), mặc định ngày đầu tháng của {@code to}
     * @param to   ngày kết thúc (yyyy-MM-dd), mặc định hôm nay theo giờ Việt Nam
     */
    @GetMapping("/overview")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ApiResponse<DashboardOverviewResponse> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(dashboardService.overview(from, to));
    }
}
