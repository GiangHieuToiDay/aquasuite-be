package com.aquasuite.ims.dto.finance.response;

import java.util.List;

/**
 * Ảnh chụp công nợ cho dashboard: số liệu tổng hợp và nhóm khách nợ quá hạn lớn nhất,
 * được tính trong cùng một lần đọc dữ liệu công nợ.
 */
public record DebtOverviewResponse(
        DebtDashboardStatsResponse stats,
        List<CustomerDebtSummaryResponse> topOverdueCustomers) {}
