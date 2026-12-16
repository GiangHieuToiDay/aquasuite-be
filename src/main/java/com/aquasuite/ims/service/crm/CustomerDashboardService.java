package com.aquasuite.ims.service.crm;

import com.aquasuite.ims.dto.crm.response.CustomerDashboardResponse;

import java.util.UUID;

public interface CustomerDashboardService {

    CustomerDashboardResponse getDashboard(UUID customerId, boolean includeFullDebt);
}
