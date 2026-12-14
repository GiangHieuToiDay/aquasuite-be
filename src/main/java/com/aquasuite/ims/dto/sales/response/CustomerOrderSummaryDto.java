package com.aquasuite.ims.dto.sales.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
public record CustomerOrderSummaryDto(
        UUID orderId,
        String orderCode,
        String orderChannel,
        String orderType,
        OffsetDateTime orderDate,
        LocalDate dueDate,
        String orderStatus,
        String paymentStatus,
        BigDecimal totalAmount,
        String quotationCode,
        String projectName
) {}
