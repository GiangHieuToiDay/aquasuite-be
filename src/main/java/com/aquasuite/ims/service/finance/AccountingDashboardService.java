package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.response.AccountingCashflowResponse;
import com.aquasuite.ims.dto.finance.response.AccountingDashboardOverviewResponse;
import com.aquasuite.ims.dto.finance.response.AccountingTaskCenterResponse;

import java.time.LocalDate;
import java.util.UUID;

public interface AccountingDashboardService {

    AccountingDashboardOverviewResponse getOverview(
            LocalDate from,
            LocalDate to,
            UUID cashAccountId,
            UUID supplierId);

    AccountingCashflowResponse getCashflow(
            String granularity,
            LocalDate from,
            LocalDate to,
            UUID cashAccountId);

    AccountingTaskCenterResponse getTaskCenter();
}
