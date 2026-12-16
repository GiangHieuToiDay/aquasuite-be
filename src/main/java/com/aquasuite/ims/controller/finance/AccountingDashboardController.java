package com.aquasuite.ims.controller.finance;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.finance.response.AccountingCashflowResponse;
import com.aquasuite.ims.dto.finance.response.AccountingDashboardOverviewResponse;
import com.aquasuite.ims.dto.finance.response.AccountingTaskCenterResponse;
import com.aquasuite.ims.service.finance.AccountingDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/finance")
@PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER')")
@RequiredArgsConstructor
public class AccountingDashboardController {

    private final AccountingDashboardService accountingDashboardService;

    @GetMapping("/dashboard/overview")
    public ApiResponse<AccountingDashboardOverviewResponse> getOverview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID cashAccountId,
            @RequestParam(required = false) UUID supplierId) {
        return ApiResponse.ok(accountingDashboardService.getOverview(from, to, cashAccountId, supplierId));
    }

    @GetMapping("/dashboard/cashflow")
    public ApiResponse<AccountingCashflowResponse> getCashflow(
            @RequestParam(defaultValue = "DAY") String granularity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID cashAccountId) {
        return ApiResponse.ok(accountingDashboardService.getCashflow(granularity, from, to, cashAccountId));
    }

    @GetMapping("/task-center")
    public ApiResponse<AccountingTaskCenterResponse> getTaskCenter() {
        return ApiResponse.ok(accountingDashboardService.getTaskCenter());
    }
}
