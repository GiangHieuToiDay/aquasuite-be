package com.aquasuite.ims.service.sales;

import com.aquasuite.ims.dto.sales.request.ProjectDepositRequests.*;
import com.aquasuite.ims.dto.sales.response.ProjectDepositView;
import java.util.UUID;

public interface ProjectDepositService {
    ProjectDepositView get(UUID orderId);

    ProjectDepositView updateSchedule(UUID orderId, Schedule request);

    ProjectDepositView requestReservation(UUID orderId, Selection request);

    ProjectDepositView createAndDeposit(CreateOrderDeposit request);

    ProjectDepositView deposit(UUID orderId, Deposit request);

    ProjectDepositView synchronizeReservations(UUID orderId, Hold request);
}
