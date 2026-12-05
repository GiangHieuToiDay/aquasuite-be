package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Builder
public record AccountingDashboardOverviewResponse(
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal totalCashBalance,
        BigDecimal totalBankBalance,
        BigDecimal totalLiquidAssets,
        long lowBalanceAccountCount,
        BigDecimal totalReceivablesAr,
        BigDecimal overdueReceivablesAr,
        BigDecimal totalPayablesAp,
        BigDecimal overduePayablesAp,
        BigDecimal dueSoonPayablesAp,
        BigDecimal periodGrossRevenue,
        BigDecimal periodNetRevenue,
        BigDecimal periodOperatingExpense,
        BigDecimal periodProvisionalProfit,
        BigDecimal todayCashIn,
        BigDecimal todayCashOut,
        BigDecimal todayNetCashflow,
        long unreconciledBankTransferCount,
        long unallocatedReceiptCount,
        long pendingVoucherApprovalCount,
        long mismatchedSupplierInvoiceCount,
        long pendingRefundCount,
        List<SmartAccountingAlertItem> alerts
) {}
