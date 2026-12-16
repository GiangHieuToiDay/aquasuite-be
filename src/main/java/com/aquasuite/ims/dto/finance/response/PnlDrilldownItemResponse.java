package com.aquasuite.ims.dto.finance.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Builder
public record PnlDrilldownItemResponse(
        String lineCode,
        String documentType,
        UUID documentId,
        String documentCode,
        LocalDate documentDate,
        String partnerName,
        String categoryOrChannel,
        BigDecimal amount,
        String description
) {}
