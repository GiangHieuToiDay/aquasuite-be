package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;

import java.time.LocalDate;

/** Tổng hợp số liệu dashboard tổng quan cho Shop Owner. */
public interface DashboardService {

    /**
     * Tổng hợp KPI, xu hướng theo ngày, việc cần xử lý và cảnh báo cho khoảng ngày [from, to] theo giờ Việt Nam.
     * Bỏ trống {@code from} thì lấy ngày đầu tháng của {@code to}; bỏ trống {@code to} thì lấy hôm nay.
     *
     * @param from ngày bắt đầu (bao gồm), có thể null
     * @param to   ngày kết thúc (bao gồm), có thể null
     */
    DashboardOverviewResponse overview(LocalDate from, LocalDate to);
}
