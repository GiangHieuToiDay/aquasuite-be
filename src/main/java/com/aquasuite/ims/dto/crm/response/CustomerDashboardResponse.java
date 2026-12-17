package com.aquasuite.ims.dto.crm.response;

import com.aquasuite.ims.dto.finance.response.CustomerCreditSummaryResponse;
import com.aquasuite.ims.dto.finance.response.CustomerDebtDetailResponse;
import com.aquasuite.ims.dto.sales.response.CustomerOrderSummaryDto;
import com.aquasuite.ims.dto.sales.response.CustomerQuotationSummaryDto;
import com.aquasuite.ims.dto.servicedesk.response.WarrantyRecordListItemResponse;
import com.aquasuite.ims.dto.servicedesk.response.WarrantyTicketListItemResponse;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.List;

@Builder
public record CustomerDashboardResponse(
        CustomerResponse profile,
        boolean hasLoginAccount,
        String linkedUsername,
        String linkedAccountEmail,
        String linkedAccountStatus,
        List<String> projects,
        List<DeliveryAddressResponse> deliveryAddresses,
        KpiSummary kpi,
        List<CustomerOrderSummaryDto> orders,
        List<CustomerQuotationSummaryDto> quotations,
        List<WarrantyRecordListItemResponse> warrantyCards,
        List<WarrantyTicketListItemResponse> warrantyTickets,
        CustomerCreditSummaryResponse creditSummary,
        CustomerDebtDetailResponse debtDetail
) {
    @Builder
    public record KpiSummary(
            int totalOrders,
            int completedOrders,
            BigDecimal totalSpent,
            int totalQuotations,
            int totalWarrantyCards,
            int activeWarrantyCards,
            int claimedWarrantyCards,
            int totalWarrantyTickets,
            int openWarrantyTickets
    ) {}
}
